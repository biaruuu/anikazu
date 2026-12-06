package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * AnimeDunya. Sub only, HLS with subtitles. It is matched using a MyAnimeList id, so it never picks a wrong season.
 * Ported from the Anivexa API.
 */
final class AnimeDunyaSource implements StreamSource {
	private static final String BASE = "https://anime-dunya.com";

	@Override
	public String getKey() {
		return "animedunya";
	}

	@Override
	public String getTitle() {
		return "AnimeDunya";
	}

	@Override
	public boolean supports(String audio) {
		return "sub".equals(audio);
	}

	@Override
	public List<Episode> getEpisodes(Context context, AniMedia media, String audio) throws Exception {
		var html = Net.get(context, BASE + "/en/anime/" + malId(media), page());

		var cdnBase = "https://cdn.anime-dunya.com/thumbnail/";
		var cdnExt = "small.jpg";

		var thumbnail = Pattern.compile("(https?://[^\\s\"'`<>]+?/thumbnail/)([a-zA-Z0-9]+?)/((?:small|large)\\.jpg)").matcher(html);

		if(thumbnail.find()) {
			cdnBase = thumbnail.group(1);
			cdnExt = thumbnail.group(3);
		}

		var episodes = extractEpisodes(html);
		var result = new ArrayList<Episode>();

		for(int i = 0; i < episodes.length(); i++) {
			var item = episodes.optJSONObject(i);
			if(item == null || item.isNull("streamId")) continue;

			var number = item.optDouble("episodeNumber", Double.NaN);
			if(Double.isNaN(number) || number != Math.floor(number) || number < 1) continue;

			String title = null;
			var translations = item.opt("translations");

			if(translations instanceof JSONArray array) {
				for(int j = 0; j < array.length(); j++) {
					var translation = array.optJSONObject(j);

					if(translation != null && "en".equals(translation.optString("language"))) {
						title = translation.optString("title", null);
						break;
					}
				}
			} else if(translations instanceof JSONObject object) {
				title = object.optString("title", null);
			}

			if(title == null || title.isBlank()) title = "Episode " + (int) number;

			result.add(new Episode((int) number, title, cdnBase + item.optString("streamId") + "/" + cdnExt));
		}

		if(result.isEmpty()) throw new IOException("AnimeDunya has no episodes");
		result.sort(Comparator.comparingInt(Episode::number));
		return result;
	}

	@Override
	public List<Stream> getStreams(Context context, AniMedia media, String audio, int number) throws Exception {
		var html = Net.get(context, BASE + "/en/play/" + malId(media) + "/" + number, page());
		var stream = extractStream(html);

		if(stream == null || stream.optString("source", "").isBlank()) {
			throw new IOException("AnimeDunya: stream source not found");
		}

		var subtitles = new ArrayList<Subtitle>();
		var array = stream.optJSONArray("subtitles");

		if(array != null) {
			for(int i = 0; i < array.length(); i++) {
				var item = array.optJSONObject(i);
				if(item == null || item.optString("src", "").isBlank()) continue;

				var title = item.optString("label", "");
				subtitles.add(new Subtitle(title.isBlank() ? item.optString("srclang", "Subtitles") : title, item.optString("src")));
			}
		}

		return List.of(new Stream("AnimeDunya", stream.optString("source"), "hls", Map.of("Referer", BASE + "/"), subtitles));
	}

	private static Map<String, String> page() {
		return Map.of("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
	}

	private static int malId(AniMedia media) throws IOException {
		if(media.idMal == null) throw new IOException("AnimeDunya: no MyAnimeList id found for this title");
		return media.idMal;
	}

	/**
	 * The page is a Next.js one, so the data is a JSON inside of an escaped string.
	 */
	private static String unescape(String value) {
		return value.replace("\\u0026", "&").replace("\\\"", "\"").replace("\\\\", "\\");
	}

	static JSONArray extractEpisodes(String html) {
		var match = Pattern.compile("\\\\?\"episodes\\\\?\":\\s*\\[").matcher(html);
		if(!match.find()) return new JSONArray();

		var depth = 1;
		var builder = new StringBuilder("[");

		for(int i = match.end(); i < html.length(); i++) {
			var c = html.charAt(i);
			if(c == '[') depth++;
			else if(c == ']') depth--;

			builder.append(c);
			if(depth == 0) break;
		}

		try {
			return new JSONArray(unescape(builder.toString()));
		} catch(Exception e) {
			return new JSONArray();
		}
	}

	@Nullable
	static JSONObject extractStream(String html) {
		var match = Pattern.compile("\\\\?\"stream\\\\?\":\\s*").matcher(html);

		if(match.find()) {
			var depth = 0;
			var started = false;
			var builder = new StringBuilder();

			for(int i = match.end(); i < html.length(); i++) {
				var c = html.charAt(i);
				if(c == '{') { depth++; started = true; }
				else if(c == '}') depth--;

				if(started) {
					builder.append(c);
					if(depth == 0) break;
				}
			}

			try {
				return new JSONObject(unescape(builder.toString()));
			} catch(Exception ignored) {}
		}

		var source = Pattern.compile("\"source\"\\s*:\\s*\"([^\"]+)\"").matcher(html);

		if(source.find()) {
			try {
				return new JSONObject().put("source", source.group(1).replace("\\", ""));
			} catch(Exception ignored) {}
		}

		return null;
	}
}
