package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.jsoup.Jsoup;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * AnimeHeaven. Sub only, direct MP4 files. Ported from the Anivexa API.
 */
final class AnimeHeavenSource implements StreamSource {
	private static final String BASE = "https://animeheaven.me";
	private static final Map<String, String> cookies = new ConcurrentHashMap<>();
	private static final Map<String, Match> matches = new ConcurrentHashMap<>();

	private record Match(String id, boolean offsetMode, int offset) {}

	@Override
	public String getKey() {
		return "animeheaven";
	}

	@Override
	public String getTitle() {
		return "AnimeHeaven";
	}

	@Override
	public boolean supports(String audio) {
		return "sub".equals(audio);
	}

	@Override
	public List<Episode> getEpisodes(Context context, AniMedia media, String audio) throws Exception {
		var match = resolve(context, media);
		var result = new ArrayList<Episode>();

		for(var row : parseEpisodes(fetch(context, "/anime.php?" + match.id(), null, null))) {
			var number = match.offsetMode() ? row.number() - match.offset() : row.number();
			if(number < 1 || (media.episodes > 0 && number > media.episodes)) continue;
			result.add(new Episode(number, "Episode " + number, null));
		}

		if(result.isEmpty()) throw new IOException("AnimeHeaven has no episodes");
		result.sort(Comparator.comparingInt(Episode::number));
		return result;
	}

	@Override
	public List<Stream> getStreams(Context context, AniMedia media, String audio, int number) throws Exception {
		var match = resolve(context, media);
		var providerNumber = match.offsetMode() ? number + match.offset() : number;
		var animePage = "/anime.php?" + match.id();

		TitleMatcher.Row episode = null;

		for(var row : parseEpisodes(fetch(context, animePage, null, null))) {
			if(row.number() == providerNumber) episode = row;
		}

		if(episode == null) throw new IOException("AnimeHeaven episode " + providerNumber + " not found");

		var headers = new HashMap<String, String>();
		headers.put("Referer", BASE + animePage);
		headers.put("Origin", BASE);
		headers.put("Cache-Control", "no-cache");

		var sources = parseGateSources(fetch(context, "/gate.php", episode.key(), headers));
		if(sources == null || sources.isEmpty()) throw new IOException("AnimeHeaven returned no playable source");

		var result = new ArrayList<Stream>();

		for(int i = 0; i < sources.size(); i++) {
			result.add(new Stream("AnimeHeaven" + (i > 0 ? " #" + (i + 1) : ""), sources.get(i), "mp4",
					Map.of("Referer", BASE + "/"), new ArrayList<>()));
		}

		return result;
	}

	private Match resolve(Context context, AniMedia media) throws Exception {
		var cached = matches.get(media.id);
		if(cached != null) return cached;

		var candidates = new ArrayList<TitleMatcher.Candidate>();

		for(var candidate : TitleMatcher.findTop(media.titles, query -> search(context, query), 6)) {
			if(!isDub(candidate)) candidates.add(candidate);
		}

		var offset = media.getPrequelOffset(context);

		var selected = TitleMatcher.select(candidates,
				candidate -> parseEpisodes(fetch(context, "/anime.php?" + candidate.extra, null, null)),
				media.episodes, media.status, offset, 0.65);

		if(selected == null || selected.extra == null) throw new IOException("AnimeHeaven doesn't have this title");

		var match = new Match(selected.extra, selected.offsetMode, offset);
		matches.put(media.id, match);
		return match;
	}

	private static boolean isDub(TitleMatcher.Candidate candidate) {
		return Pattern.compile("(?:^|[-\\s(])dub(?:bed)?(?:$|[-\\s)])", Pattern.CASE_INSENSITIVE)
				.matcher(candidate.slug + " " + candidate.text).find();
	}

	private List<TitleMatcher.Candidate> search(Context context, String query) throws IOException {
		var results = cachedSearch(context, query);

		if(results.isEmpty()) {
			var compact = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
			var noApostrophes = query.replaceAll("(?i)[’']s\\b", "").replaceAll("[’']", "");
			var variants = new LinkedHashSet<String>();

			for(var variant : new String[]{ noApostrophes, compact }) {
				if(variant.length() >= 3 && !variant.equalsIgnoreCase(query)) variants.add(variant);
			}

			for(var variant : variants) {
				try { results = cachedSearch(context, variant); } catch(IOException e) { continue; }
				if(!results.isEmpty()) break;
			}
		}

		var bySlug = new LinkedHashMap<String, TitleMatcher.Candidate>();

		for(var result : results) {
			bySlug.putIfAbsent(result.slug, result);
		}

		return new ArrayList<>(bySlug.values());
	}

	private List<TitleMatcher.Candidate> cachedSearch(Context context, String query) throws IOException {
		var html = fetch(context, "/fastsearch.php?xhr=1&s=" + URLEncoder.encode(query, StandardCharsets.UTF_8),
				null, Map.of("Accept", "text/html,*/*"));

		return parseSearchResults(html);
	}

	@NonNull
	static List<TitleMatcher.Candidate> parseSearchResults(String html) {
		var results = new ArrayList<TitleMatcher.Candidate>();

		for(var link : Jsoup.parse(html, BASE).select("a[href]")) {
			var href = link.attr("href");
			if(!Pattern.compile("anime\\.php\\?", Pattern.CASE_INSENSITIVE).matcher(href).find()) continue;

			var id = href.substring(href.indexOf('?') + 1).trim();
			var fastName = link.selectFirst(".fastname");
			var image = link.selectFirst("img");

			var title = fastName != null ? fastName.text().trim() : "";
			if(title.isEmpty() && image != null) title = image.attr("alt").trim();
			if(id.isEmpty() || title.isEmpty()) continue;

			var slug = slugify(title);
			results.add(new TitleMatcher.Candidate(slug.isEmpty() ? id : slug, title, id));
		}

		return results;
	}

	@NonNull
	static List<TitleMatcher.Row> parseEpisodes(String html) {
		var gate = Pattern.compile("(?:gate[ha]\\s*\\(|gate\\.php|episode)", Pattern.CASE_INSENSITIVE);
		var byKey = new LinkedHashMap<String, TitleMatcher.Row>();

		for(var link : Jsoup.parse(html, BASE).select("a")) {
			var text = link.text();
			var attrs = link.attr("onmouseover") + " " + link.attr("onclick") + " " + link.attr("href");
			if(!gate.matcher(attrs + " " + text).find()) continue;

			String key = null;
			var quoted = Pattern.compile("gate[ha]\\s*\\(\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(attrs);
			var bare = Pattern.compile("gate[ha]\\s*\\(\\s*([^,)\\s]+)", Pattern.CASE_INSENSITIVE).matcher(attrs);
			var query = Pattern.compile("[?&](?:key|id)=([^&#]+)", Pattern.CASE_INSENSITIVE).matcher(link.attr("href"));

			if(quoted.find()) key = quoted.group(1);
			else if(bare.find()) key = bare.group(1);
			else if(query.find()) key = query.group(1);

			var watch2 = link.selectFirst(".watch2");
			var rawNumber = watch2 != null ? watch2.text().trim() : "";

			if(rawNumber.isEmpty()) {
				var episode = Pattern.compile("episode\\s*([0-9]+(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE).matcher(text);
				var plain = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)$").matcher(text.trim());

				if(episode.find()) rawNumber = episode.group(1);
				else if(plain.find()) rawNumber = plain.group(1);
			}

			if(key == null || rawNumber.isEmpty()) continue;

			double value;

			try { value = Double.parseDouble(rawNumber.replaceFirst("^0+(\\d)", "$1")); } catch(NumberFormatException e) { continue; }
			if(value != Math.floor(value) || value < 0) continue;

			var decoded = decodeKey(key);
			byKey.put(decoded, new TitleMatcher.Row((int) value, "Episode " + (int) value, decoded, true, false));
		}

		var sorted = new ArrayList<>(byKey.values());
		sorted.sort(Comparator.comparingInt(TitleMatcher.Row::number));

		var seen = new HashSet<Integer>();
		var result = new ArrayList<TitleMatcher.Row>();

		for(var row : sorted) {
			if(seen.add(row.number())) result.add(row);
		}

		return result;
	}

	/**
	 * @return null when the site wants us to go to the real page, which means the key was rejected
	 */
	@Nullable
	static List<String> parseGateSources(String html) {
		var document = Jsoup.parse(html, BASE);

		if(Pattern.compile("watch\\s+episode\\s+on\\s+animeheaven\\.me", Pattern.CASE_INSENSITIVE)
				.matcher(document.text()).find()) return null;

		var sources = new LinkedHashSet<String>();

		for(var source : document.select("video source")) {
			var src = source.attr("src").trim();
			if(src.startsWith("//")) src = "https:" + src;
			if(src.matches("(?i)^https?://.*")) sources.add(src);
		}

		var result = new ArrayList<>(sources);
		var mp4 = Pattern.compile("\\.mp4(?:$|\\?)", Pattern.CASE_INSENSITIVE);

		// Direct mp4 files first
		result.sort((a, b) -> Boolean.compare(mp4.matcher(b).find(), mp4.matcher(a).find()));
		return result;
	}

	private static String decodeKey(String value) {
		try { return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8); } catch(Exception e) { return value; }
	}

	private static String slugify(String value) {
		return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
				.replaceAll("\\p{M}+", "")
				.replaceAll("[^a-z0-9]+", "-")
				.replaceAll("^-+|-+$", "");
	}

	private static String fetch(Context context, String path, @Nullable String key, @Nullable Map<String, String> extra) throws IOException {
		var headers = new HashMap<String, String>();
		headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
		headers.put("Referer", BASE + "/");

		var jar = new HashMap<>(cookies);
		if(key != null) jar.put("key", key);

		if(!jar.isEmpty()) {
			var cookie = new StringBuilder();

			for(var entry : jar.entrySet()) {
				if(cookie.length() > 0) cookie.append("; ");
				cookie.append(entry.getKey()).append('=').append(entry.getValue());
			}

			headers.put("Cookie", cookie.toString());
		}

		if(extra != null) headers.putAll(extra);

		var result = Net.request(context, BASE + path, headers, null);

		for(var raw : result.cookies()) {
			var parts = raw.split(";");
			var pair = parts[0].trim();
			var index = pair.indexOf('=');
			if(index <= 0) continue;

			var name = pair.substring(0, index).trim();
			var value = pair.substring(index + 1);
			var expired = false;

			for(int i = 1; i < parts.length; i++) {
				var part = parts[i].trim().toLowerCase(Locale.ROOT);

				if(part.startsWith("max-age=")) {
					try { expired = Long.parseLong(part.substring(8)) <= 0; } catch(NumberFormatException ignored) {}
				}
			}

			if(value.isEmpty() || expired) cookies.remove(name);
			else cookies.put(name, value);
		}

		if(result.code() < 200 || result.code() >= 300) {
			throw new IOException("AnimeHeaven HTTP " + result.code());
		}

		return result.body();
	}
}
