package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.Request;

/**
 * Shared tools of the providers that were ported from KiroApp. Every address a provider finds is opened once
 * with the headers it needs, so only streams that really answer are offered.
 */
final class KiroKit {
	static final String CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36";
	static final ExecutorService POOL = Executors.newCachedThreadPool();
	static final List<String> AUDIO = List.of("sub", "dub");
	private static final Pattern HEIGHT = Pattern.compile("RESOLUTION=\\d+x(\\d+)");
	private static final Pattern AUDIO_LANG = Pattern.compile("#EXT-X-MEDIA:[^\\n]*TYPE=AUDIO[^\\n]*");
	private static final Pattern LANGUAGE = Pattern.compile("LANGUAGE=\"([^\"]+)\"");

	private KiroKit() {}

	/** What to play, in KiroApp's words. */
	record Req(int animeId, int episode, List<String> titles, int year, int malId, int total) {}

	/** A stream together with the audio it really carries. */
	record Out(String kind, StreamSource.Stream stream) {}

	record Checked(boolean hls, int height, int ms, Set<String> langs) {}

	interface Provider {
		String name();

		List<Out> resolve(Context context, Req request) throws Exception;
	}

	@NonNull
	static Req request(@NonNull AniMedia media, int episode) {
		var titles = new LinkedHashSet<String>();
		if(media.titleEnglish != null && !media.titleEnglish.isBlank()) titles.add(media.titleEnglish);
		if(media.titleRomaji != null && !media.titleRomaji.isBlank()) titles.add(media.titleRomaji);
		titles.addAll(media.titles);

		return new Req(Integer.parseInt(media.id), episode, new ArrayList<>(titles), media.startYear,
				media.idMal != null ? media.idMal : 0, media.episodes);
	}

	// ------------------------------------------------------------------ http

	@Nullable
	static String text(Context context, String url, Map<String, String> headers) {
		try {
			var result = Net.request(context, url, headers, null);
			return result.code() >= 200 && result.code() < 300 ? result.body() : null;
		} catch(Exception e) {
			return null;
		}
	}

	@Nullable
	static JSONObject json(Context context, String url, Map<String, String> headers) {
		try {
			var text = text(context, url, headers);
			return text == null ? null : new JSONObject(text);
		} catch(Exception e) {
			return null;
		}
	}

	static String enc(String value) {
		try {
			return java.net.URLEncoder.encode(value, "UTF-8");
		} catch(Exception e) {
			return value;
		}
	}

	@NonNull
	static Map<String, String> headers(String referer) {
		var map = new LinkedHashMap<String, String>();
		map.put("User-Agent", CHROME);
		map.put("Referer", referer);
		map.put("Origin", origin(referer));
		return map;
	}

	static String origin(String referer) {
		var value = referer;
		while(value.endsWith("/")) value = value.substring(0, value.length() - 1);
		return value;
	}

	static int heightOf(@Nullable String quality) {
		if(quality == null) return 0;
		var matcher = Pattern.compile("(\\d{3,4})").matcher(quality);
		return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
	}

	// ------------------------------------------------------------------ stream checks

	/**
	 * Opens a stream address with its headers: an HLS playlist (with its best height and audio languages) or a media file.
	 * @return null when it doesn't answer
	 */
	@Nullable
	static Checked check(Context context, String url, Map<String, String> headers) {
		var start = System.nanoTime();

		try {
			var builder = new Request.Builder().url(url);
			for(var header : headers.entrySet()) builder.header(header.getKey(), header.getValue());
			builder.header("Range", "bytes=0-");

			try(var response = Net.client(context, 8).newCall(builder.build()).execute()) {
				if(!response.isSuccessful() || response.body() == null) return null;

				var stream = response.body().byteStream();
				var head = readUpTo(stream, 7);
				var ms = (int) ((System.nanoTime() - start) / 1_000_000L);

				if(!new String(head, StandardCharsets.UTF_8).equals("#EXTM3U")) return new Checked(false, 0, ms, Set.of());

				var text = "#EXTM3U" + new String(readUpTo(stream, 1_000_000), StandardCharsets.UTF_8);
				var langs = new HashSet<String>();
				var audio = AUDIO_LANG.matcher(text);

				while(audio.find()) {
					var language = LANGUAGE.matcher(audio.group());
					if(language.find()) langs.add(language.group(1).toLowerCase(Locale.ROOT).split("-")[0]);
				}

				int best = 0;
				var height = HEIGHT.matcher(text);
				while(height.find()) best = Math.max(best, Integer.parseInt(height.group(1)));

				return new Checked(true, best, ms, langs);
			}
		} catch(Exception e) {
			return null;
		}
	}

	private static byte[] readUpTo(java.io.InputStream stream, int limit) throws java.io.IOException {
		var out = new java.io.ByteArrayOutputStream();
		var buffer = new byte[8192];

		while(out.size() < limit) {
			var read = stream.read(buffer, 0, Math.min(buffer.length, limit - out.size()));
			if(read < 0) break;
			out.write(buffer, 0, read);
		}

		return out.toByteArray();
	}

	/**
	 * Checks the address and wraps it as a stream. The title carries the resolution, "Provider Label 1080p".
	 */
	@Nullable
	static Out source(Context context, String provider, String label, String url, Map<String, String> headers,
	                  String audio, List<StreamSource.Subtitle> subs, int qualityHint) {
		var checked = check(context, url, headers);
		if(checked == null) return null;

		// Some servers file a stream under the wrong audio. When the playlist names its audio language, believe it
		var kind = audio;
		var hasJa = checked.langs().contains("ja") || checked.langs().contains("jpn");
		var hasEn = checked.langs().contains("en") || checked.langs().contains("eng");
		if("dub".equals(audio) && hasJa && !hasEn) kind = "sub";
		else if("sub".equals(audio) && hasEn && !hasJa) kind = "dub";

		var height = checked.hls() ? (checked.height() > 0 ? checked.height() : qualityHint) : qualityHint;
		var title = provider + " " + label + (height > 0 ? " " + height + "p" : "");

		return new Out(kind, new StreamSource.Stream(title, url, checked.hls() ? "hls" : "mp4", headers, subs));
	}

	/** Runs jobs side by side and gathers what each returns. Slow ones are dropped after {@code seconds}. */
	@NonNull
	static List<Out> gather(@NonNull List<Callable<List<Out>>> jobs, long seconds) {
		var out = new ArrayList<Out>();

		try {
			for(Future<List<Out>> future : POOL.invokeAll(jobs, seconds, TimeUnit.SECONDS)) {
				try {
					out.addAll(future.get());
				} catch(Exception ignored) {}
			}
		} catch(InterruptedException e) {
			Thread.currentThread().interrupt();
		}

		return out;
	}

	// ------------------------------------------------------------------ subtitles

	static String languageCode(String label) {
		var l = label.toLowerCase(Locale.ROOT);
		if(l.startsWith("english") || l.equals("en")) return "en";
		if(l.startsWith("spanish") || l.startsWith("espa")) return "es";
		if(l.startsWith("portug")) return "pt";
		if(l.startsWith("french") || l.startsWith("fran")) return "fr";
		if(l.startsWith("german") || l.startsWith("deutsch")) return "de";
		if(l.startsWith("indonesian")) return "id";
		if(l.startsWith("arabic")) return "ar";
		return "und";
	}

	/** Subtitle files from a list of {url|file, label|lang|language|name, kind}. Previews and playlists are left out. */
	@NonNull
	static List<StreamSource.Subtitle> subtitles(@Nullable JSONArray array) {
		var out = new ArrayList<StreamSource.Subtitle>();
		if(array == null) return out;

		for(int i = 0; i < array.length(); i++) {
			var track = array.optJSONObject(i);
			if(track == null) continue;

			var url = track.optString("url", track.optString("file", ""));
			if(!url.startsWith("http")) continue;

			var kind = track.optString("kind", "").toLowerCase(Locale.ROOT);
			var low = url.toLowerCase(Locale.ROOT);

			if(kind.equals("thumbnails") || low.contains("thumbnail") || low.contains("sprite") || low.contains("/preview")) continue;
			if(low.endsWith(".m3u8")) continue;

			var label = "";

			for(var key : new String[]{ "label", "lang", "language", "name" }) {
				var value = track.optString(key, "");

				if(!value.isBlank() && !value.equals("null")) {
					label = value;
					break;
				}
			}

			if(label.isBlank() || label.equalsIgnoreCase("auto") || label.equalsIgnoreCase("und")) label = "English";
			out.add(new StreamSource.Subtitle(label, url));
		}

		out.sort(Comparator.comparingInt(s -> languageCode(s.title()).equals("en") ? 0 : 1));
		return out;
	}

	// ------------------------------------------------------------------ title matching

	static String norm(String value) {
		return value.toLowerCase(Locale.ROOT).replaceAll("\\(.*?\\)", " ").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
	}

	private static final Pattern SEASON_WORDS = Pattern.compile("\\b(season|part|cour|2nd|3rd|4th|5th|ii|iii|iv)\\b");

	private static Set<String> tokens(String value) {
		var out = new HashSet<String>();
		for(var token : norm(value).split(" ")) if(!token.isEmpty()) out.add(token);
		return out;
	}

	private static int trailingNumber(String value) {
		var matcher = Pattern.compile("(\\d+)(?:st|nd|rd|th)?\\s*(?:season)?\\s*$").matcher(norm(value));

		try {
			return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
		} catch(NumberFormatException e) {
			return 0;
		}
	}

	/** 0..1, how well a candidate title matches the wanted titles. "Season 2" doesn't match "Season 3" or a base series. */
	static double titleScore(String candidate, List<String> wanted) {
		var c = tokens(candidate);
		if(c.isEmpty()) return 0;
		double best = 0;

		for(var title : wanted) {
			var t = tokens(title);
			if(t.isEmpty()) continue;

			var common = new HashSet<>(c);
			common.retainAll(t);
			double score = (double) common.size() / (c.size() + t.size() - common.size());
			if(norm(candidate).equals(norm(title))) score = 1;

			int a = trailingNumber(candidate), b = trailingNumber(title);
			boolean seasonA = SEASON_WORDS.matcher(norm(candidate)).find() || (a >= 2 && a <= 9);
			boolean seasonB = SEASON_WORDS.matcher(norm(title)).find() || (b >= 2 && b <= 9);
			if(a != b && (seasonA || seasonB)) score *= .5;

			best = Math.max(best, score);
		}

		return best;
	}

	static List<String> queries(Req request) {
		var out = new LinkedHashSet<String>();

		for(var title : request.titles()) {
			var query = title.replace("-", " ").replaceAll("\\s+", " ").trim();
			if(!query.isEmpty()) out.add(query);
			if(out.size() >= 3) break;
		}

		return new ArrayList<>(out);
	}
}
