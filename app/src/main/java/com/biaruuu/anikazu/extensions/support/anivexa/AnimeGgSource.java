package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.jsoup.Jsoup;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * AnimeGG. Sub and dub, direct MP4 files. Ported from the Anivexa API.
 */
final class AnimeGgSource implements StreamSource {
	private static final String BASE = "https://www.animegg.org";
	private static final Map<String, Resolved> resolved = new ConcurrentHashMap<>();

	private record Match(String slug, boolean offsetMode, int offset) {}
	private record Resolved(@Nullable Match sub, @Nullable Match dub) {}

	@Override
	public String getKey() {
		return "animegg";
	}

	@Override
	public String getTitle() {
		return "AnimeGG";
	}

	@Override
	public boolean supports(String audio) {
		return true;
	}

	@Override
	public List<Episode> getEpisodes(Context context, AniMedia media, String audio) throws Exception {
		var match = match(context, media, audio);
		var result = new ArrayList<Episode>();

		for(var row : scrapeSeries(context, match.slug())) {
			if("sub".equals(audio) ? !row.hasSub() : !row.hasDub()) continue;

			var number = match.offsetMode() ? row.number() - match.offset() : row.number();
			if(number < 1 || (media.episodes > 0 && number > media.episodes)) continue;
			result.add(new Episode(number, row.title(), null));
		}

		if(result.isEmpty()) throw new IOException("AnimeGG has no " + audio + " episodes");
		result.sort(Comparator.comparingInt(Episode::number));
		return result;
	}

	@Override
	public List<Stream> getStreams(Context context, AniMedia media, String audio, int number) throws Exception {
		var match = match(context, media, audio);
		var providerNumber = match.offsetMode() ? number + match.offset() : number;

		TitleMatcher.Row episode = null;

		for(var row : scrapeSeries(context, match.slug())) {
			if(row.number() == providerNumber) episode = row;
		}

		if(episode == null) throw new IOException("AnimeGG episode " + providerNumber + " not found");

		var html = Net.get(context, BASE + "/" + episode.key(), Map.of("Referer", BASE));
		var streams = new ArrayList<Stream>();
		IOException lastError = null;

		for(var tab : Jsoup.parse(html, BASE).select("a[data-toggle=tab]")) {
			var embedId = tab.attr("data-id");
			if(embedId.isBlank()) continue;

			var server = tab.attr("data-mirror").isBlank() ? "AnimeGG" : tab.attr("data-mirror");
			var version = tab.attr("data-version").isBlank() ? "subbed" : tab.attr("data-version");
			if((version.startsWith("dub") ? "dub" : "sub").equals(audio) == false) continue;

			try {
				streams.addAll(scrapeEmbed(context, embedId, server));
			} catch(IOException e) {
				lastError = e;
			}
		}

		if(streams.isEmpty()) {
			throw lastError != null ? lastError : new IOException("AnimeGG returned no playable source");
		}

		return streams;
	}

	@NonNull
	private List<Stream> scrapeEmbed(Context context, String embedId, String server) throws IOException {
		var html = Net.get(context, BASE + "/embed/" + embedId, Map.of("Referer", BASE));
		var matcher = Pattern.compile("var\\s+videoSources\\s*=\\s*(\\[[\\s\\S]*?\\]);").matcher(html);
		var result = new ArrayList<Stream>();
		if(!matcher.find()) return result;

		try {
			var json = matcher.group(1)
					.replaceAll("([{,]\\s*)([a-zA-Z_][a-zA-Z0-9_]*)\\s*:", "$1\"$2\":")
					.replaceAll(":\\s*'([^']*)'", ": \"$1\"");

			var array = new JSONArray(json);

			for(int i = 0; i < array.length(); i++) {
				var item = array.getJSONObject(i);
				var file = item.optString("file", "");
				if(file.isBlank()) continue;

				var url = file.startsWith("http") ? file : BASE + file;
				var quality = item.optString("label", "");

				result.add(new Stream(server + (quality.isBlank() ? "" : " " + quality), url,
						url.contains(".m3u8") ? "hls" : "mp4", Map.of("Referer", BASE + "/"), new ArrayList<>()));
			}
		} catch(Exception e) {
			throw new IOException("AnimeGG: Failed to read the sources", e);
		}

		return result;
	}

	private Match match(Context context, AniMedia media, String audio) throws Exception {
		var resolved = AnimeGgSource.resolved.get(media.id);

		if(resolved == null) {
			resolved = resolve(context, media);
			AnimeGgSource.resolved.put(media.id, resolved);
		}

		var match = "sub".equals(audio) ? resolved.sub() : resolved.dub();
		if(match == null) throw new IOException("AnimeGG doesn't have " + audio + " for this title");
		return match;
	}

	private Resolved resolve(Context context, AniMedia media) throws Exception {
		var candidates = TitleMatcher.findTop(media.titles, query -> search(context, query), 6);
		var offset = media.getPrequelOffset(context);
		var single = "MOVIE".equalsIgnoreCase(media.format) || media.episodes == 1;
		var pages = new HashMap<String, List<TitleMatcher.Row>>();

		Match[] found = new Match[2];

		for(int i = 0; i < 2; i++) {
			var audio = i == 0 ? "sub" : "dub";
			var matching = new ArrayList<TitleMatcher.Candidate>();

			for(var candidate : candidates) {
				var explicit = explicitAudio(candidate);
				if(explicit == null || explicit.equals(audio)) matching.add(candidate);
			}

			var selected = TitleMatcher.select(matching, candidate -> {
				List<TitleMatcher.Row> rows;

				synchronized(pages) { rows = pages.get(candidate.slug); }

				if(rows == null) {
					rows = scrapeSeries(context, candidate.slug);
					synchronized(pages) { pages.put(candidate.slug, rows); }
				}

				var filtered = new ArrayList<TitleMatcher.Row>();

				for(var row : rows) {
					if(audio.equals("sub") ? row.hasSub() : row.hasDub()) filtered.add(row);
				}

				return filtered;
			}, media.episodes, media.status, offset, single ? 0.9 : 0.65);

			if(selected != null) found[i] = new Match(selected.slug, selected.offsetMode, offset);
		}

		if(found[0] == null && found[1] == null) throw new IOException("AnimeGG doesn't have this title");
		return new Resolved(found[0], found[1]);
	}

	@Nullable
	private static String explicitAudio(TitleMatcher.Candidate candidate) {
		var value = candidate.slug + " " + candidate.text;
		if(Pattern.compile("(?:^|[-\\s(])dub(?:bed)?(?:$|[-\\s)])", Pattern.CASE_INSENSITIVE).matcher(value).find()) return "dub";
		if(Pattern.compile("(?:^|[-\\s(])sub(?:bed)?(?:$|[-\\s)])", Pattern.CASE_INSENSITIVE).matcher(value).find()) return "sub";
		return null;
	}

	private List<TitleMatcher.Candidate> search(Context context, String query) throws IOException {
		var results = parseSearch(Net.get(context, BASE + "/search/?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8), null));
		var compact = query.split("\\s+")[0].replaceAll("[^a-zA-Z0-9]", "");

		if(compact.length() >= 4 && !compact.equalsIgnoreCase(query)) {
			try {
				var extra = parseSearch(Net.get(context, BASE + "/search/?q=" + URLEncoder.encode(compact, StandardCharsets.UTF_8), null));

				for(var candidate : extra) {
					var exists = false;
					for(var existing : results) if(existing.slug.equals(candidate.slug)) exists = true;
					if(!exists) results.add(candidate);
				}
			} catch(IOException ignored) {}
		}

		return results;
	}

	@NonNull
	static List<TitleMatcher.Candidate> parseSearch(String html) {
		var results = new ArrayList<TitleMatcher.Candidate>();
		var series = Pattern.compile("^/series/([^/?#]+)");

		for(var link : Jsoup.parse(html, BASE).select("a.mse")) {
			var matcher = series.matcher(link.attr("href"));
			if(!matcher.find()) continue;

			var slug = matcher.group(1);
			var strong = link.selectFirst("strong");
			var text = strong != null && !strong.text().isBlank() ? strong.text().trim() : slug.replace('-', ' ');
			results.add(new TitleMatcher.Candidate(slug, text, null));
		}

		return results;
	}

	@NonNull
	static List<TitleMatcher.Row> scrapeSeries(Context context, String slug) throws IOException {
		return parseSeries(slug, Net.get(context, BASE + "/series/" + slug, null));
	}

	@NonNull
	static List<TitleMatcher.Row> parseSeries(String slug, String html) {
		var document = Jsoup.parse(html, BASE);
		var isDubVariant = Pattern.compile("(?:^|[-\\s(])dub(?:bed)?(?:$|[-\\s)])", Pattern.CASE_INSENSITIVE)
				.matcher(slug + " " + document.title()).find();

		var rows = new ArrayList<TitleMatcher.Row>();

		for(var item : document.select("li")) {
			var link = item.selectFirst("a.anm_det_pop");
			if(link == null) continue;

			var href = link.attr("href").replaceAll("#.*$", "").replaceFirst("^/", "");
			var strongElement = item.selectFirst("strong");
			var strong = strongElement != null ? strongElement.text().trim() : "";

			var range = Pattern.compile("(\\d+)-(\\d+)\\s*$").matcher(strong);
			var single = Pattern.compile("(\\d+)\\s*$").matcher(strong);

			int number;

			if(range.find()) number = Integer.parseInt(range.group(1));
			else if(single.find()) number = Integer.parseInt(single.group(1));
			else continue;

			if(href.isEmpty()) continue;

			var titleElement = item.selectFirst("i.anititle");
			var title = titleElement != null && !titleElement.text().isBlank() ? titleElement.text().trim() : strong;

			var hasSub = !item.select(".btn-subbed").isEmpty();
			var hasDub = !item.select(".btn-dubbed").isEmpty();

			rows.add(new TitleMatcher.Row(number, title, href, hasSub, hasDub || (!hasSub && !hasDub && isDubVariant)));
		}

		rows.sort(Comparator.comparingInt(TitleMatcher.Row::number));

		var result = new ArrayList<TitleMatcher.Row>();
		var seen = new java.util.HashSet<Integer>();

		for(var row : rows) {
			if(seen.add(row.number())) result.add(row);
		}

		return result;
	}
}
