package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.biaruuu.anikazu.BuildConfig;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The transparent title logo of an anime (the stylised name that sits on a streaming service's hero), from TMDB.
 * It needs a TMDB_API_KEY in the build. Without one, or when no logo exists, it returns null and the plain title is shown.
 */
public final class TitleLogo {
	private static final String TAG = "TitleLogo";
	private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, String[]> MATCH = new ConcurrentHashMap<>();
	private static final Map<String, String> ART = new ConcurrentHashMap<>();
	private static final String NONE = "";

	private TitleLogo() {}

	/** Blocking, call it off the main thread. Tries every known title of the anime. */
	@Nullable
	public static String find(Context context, @Nullable List<String> titles) {
		var key = BuildConfig.TMDB_API_KEY;

		if(key == null || key.isBlank()) {
			Log.w(TAG, "No TMDB key in this build, so there are no title logos");
			return null;
		}

		if(titles == null || titles.isEmpty()) return null;

		var cacheKey = key(titles);
		var cached = CACHE.get(cacheKey);
		if(cached != null) return cached.isEmpty() ? null : cached;

		String found = null;
		var any = false;

		try {
			// The best match first, then the next ones when TMDB has no logo for it (a season entry, say)
			for(var match : candidates(context, titles)) {
				any = true;

				// Every language: an English logo is best, but any logo beats a plain title
				var images = new JSONObject(get(context, "/" + match[0] + "/" + match[1] + "/images"))
						.optJSONArray("logos");
				double best = -1;

				for(int i = 0; images != null && i < images.length(); i++) {
					var logo = images.getJSONObject(i);
					var path = logo.optString("file_path", "");
					if(path.isEmpty() || path.endsWith(".svg")) continue;

					var language = logo.optString("iso_639_1", "");
					double score = ("en".equals(language) ? 100 : language.isEmpty() || "null".equals(language) ? 70 : "ja".equals(language) ? 50 : 10)
							+ logo.optDouble("vote_average", 0) * 3 + Math.min(logo.optDouble("width", 0), 2000) / 1000;

					if(score > best) {
						best = score;
						found = "https://image.tmdb.org/t/p/w780" + path;
					}
				}

				if(found != null) break;
			}

			Log.d(TAG, "Logo for \"" + cacheKey + "\": " + found);
		} catch(Exception e) {
			Log.w(TAG, "Failed to find a logo for \"" + cacheKey + "\"", e);
			return null; // Not cached, tried again next time
		}

		// No TMDB entry found at all may be a hiccup, so only a real "this entry has no logo" is remembered
		if(found != null || any) CACHE.put(cacheKey, found == null ? NONE : found);
		return found;
	}

	/**
	 * A clean, high resolution backdrop (no title text on it) for the hero, 1920 pixels wide. Null when TMDB has none,
	 * then the AniList cover is used. Blocking, call it off the main thread.
	 */
	@Nullable
	public static String backdrop(Context context, @Nullable List<String> titles) {
		var key = BuildConfig.TMDB_API_KEY;
		if(key == null || key.isBlank() || titles == null || titles.isEmpty()) return null;

		var cacheKey = key(titles);
		var cached = ART.get(cacheKey);
		if(cached != null) return cached.isEmpty() ? null : cached;

		String found = null;

		try {
			var match = match(context, titles);

			if(match != null) {
				var images = new JSONObject(get(context, "/" + match[0] + "/" + match[1] + "/images?include_image_language=null"))
						.optJSONArray("backdrops");
				double best = -1;

				for(int i = 0; images != null && i < images.length(); i++) {
					var image = images.getJSONObject(i);
					var path = image.optString("file_path", "");
					if(path.isEmpty() || image.optInt("width") < 1280) continue;

					// Sharp first, then liked by people
					double score = Math.min(image.optDouble("width", 0), 3840) / 3840 * 4 + image.optDouble("vote_average", 0);

					if(score > best) {
						best = score;
						found = "https://image.tmdb.org/t/p/w1280" + path;
					}
				}

				// A larger file than 1280px is worth it on a phone with a 1440 pixel tall screen
				if(found != null) found = found.replace("/w1280/", "/original/");
			}
		} catch(Exception e) {
			return null;
		}

		ART.put(cacheKey, found == null ? NONE : found);
		return found;
	}

	private static final Map<String, String> RATING = new ConcurrentHashMap<>();

	/** The age rating shown on Crunchyroll style badges ("7+", "12+", "14+", "18+"), from TMDB. Null when unknown. Blocking. */
	@Nullable
	public static String rating(Context context, @Nullable List<String> titles) {
		var key = BuildConfig.TMDB_API_KEY;
		if(key == null || key.isBlank() || titles == null || titles.isEmpty()) return null;

		var cacheKey = key(titles);
		var cached = RATING.get(cacheKey);
		if(cached != null) return cached.isEmpty() ? null : cached;

		String certification = null;

		try {
			var match = match(context, titles);

			if(match != null && match[0].equals("tv")) {
				var results = new JSONObject(get(context, "/tv/" + match[1] + "/content_ratings")).optJSONArray("results");

				for(int i = 0; results != null && i < results.length(); i++) {
					var item = results.getJSONObject(i);
					var value = item.optString("rating", "");
					if(value.isEmpty()) continue;
					if("US".equals(item.optString("iso_3166_1"))) { certification = value; break; }
					if(certification == null) certification = value;
				}
			} else if(match != null) {
				var results = new JSONObject(get(context, "/movie/" + match[1] + "/release_dates")).optJSONArray("results");

				for(int i = 0; results != null && i < results.length(); i++) {
					var item = results.getJSONObject(i);
					var dates = item.optJSONArray("release_dates");

					for(int j = 0; dates != null && j < dates.length(); j++) {
						var value = dates.getJSONObject(j).optString("certification", "");
						if(value.isEmpty()) continue;
						if("US".equals(item.optString("iso_3166_1"))) { certification = value; break; }
						if(certification == null) certification = value;
					}

					if("US".equals(item.optString("iso_3166_1")) && certification != null) break;
				}
			}
		} catch(Exception e) {
			return null;
		}

		var age = age(certification);
		RATING.put(cacheKey, age == null ? NONE : age);
		return age;
	}

	@Nullable
	static String age(@Nullable String certification) {
		if(certification == null) return null;

		return switch(certification.trim().toUpperCase(Locale.ROOT)) {
			case "TV-Y", "TV-G", "G", "ALL" -> "All";
			case "TV-Y7", "TV-Y7-FV" -> "7+";
			case "TV-PG", "PG" -> "12+";
			case "TV-14", "PG-13" -> "14+";
			case "TV-MA", "R", "NC-17" -> "18+";
			default -> null;
		};
	}

	private static final Map<String, Long> MISSED_AT = new ConcurrentHashMap<>();
	private static final Map<String, List<String[]>> FOUND = new ConcurrentHashMap<>();

	private static String key(List<String> titles) {
		for(var title : titles) {
			if(title != null && !title.isBlank()) return base(title);
		}

		return "";
	}

	/** {"tv" or "movie", id} of the TMDB entry that is this anime, or null. */
	@Nullable
	private static String[] match(Context context, List<String> titles) throws Exception {
		var list = candidates(context, titles);
		return list.isEmpty() ? null : list.get(0);
	}

	/** Up to three TMDB entries that could be this anime, the likeliest first. A miss is only remembered for ten minutes. */
	private static List<String[]> candidates(Context context, List<String> titles) throws Exception {
		var cacheKey = key(titles);
		var known = FOUND.get(cacheKey);
		if(known != null) return known;

		var missed = MISSED_AT.get(cacheKey);
		if(missed != null && System.currentTimeMillis() - missed < 10 * 60 * 1000) return List.of();

		var tried = new HashSet<String>();
		var found = new java.util.LinkedHashMap<String, double[]>(); // "type:id" -> {score}

		for(var title : titles.subList(0, Math.min(8, titles.size()))) {
			if(title == null || title.isBlank()) continue;

			// The full title, and the title without its season: "The Apothecary Diaries Season 2" is "The Apothecary Diaries" on TMDB
			for(var query : new String[]{ title, base(title) }) {
				if(query.isBlank() || !tried.add(query.toLowerCase(Locale.ROOT))) continue;

				var results = new JSONObject(get(context, "/search/multi?language=en-US&include_adult=false&query=" + URLEncoder.encode(query, "UTF-8")))
						.optJSONArray("results");

				for(int i = 0; results != null && i < Math.min(10, results.length()); i++) {
					var item = results.getJSONObject(i);
					var type = item.optString("media_type");
					if(!type.equals("tv") && !type.equals("movie")) continue;

					var score = 0.0;

					for(var wanted : titles) {
						score = Math.max(score, similarity(wanted, item.optString("name", item.optString("title"))));
						score = Math.max(score, similarity(wanted, item.optString("original_name", item.optString("original_title"))));
					}

					// Anime is animation from Japan, so such an entry may be accepted on a weaker name match
					var animation = false;
					var genres = item.optJSONArray("genre_ids");
					for(int g = 0; genres != null && g < genres.length(); g++) if(genres.optInt(g) == 16) animation = true;

					var accepted = score >= .75 || (animation && score >= .5);
					if(!accepted) continue;

					var id = type + ":" + item.optInt("id");
					var total = score + (animation ? .1 : 0);
					var old = found.get(id);
					if(old == null || old[0] < total) found.put(id, new double[]{ total });
				}
			}

			if(found.size() >= 3) break;
		}

		var sorted = new ArrayList<>(found.entrySet());
		sorted.sort((x, y) -> Double.compare(y.getValue()[0], x.getValue()[0]));

		var result = new ArrayList<String[]>();

		for(var entry : sorted) {
			if(result.size() >= 3) break;
			result.add(entry.getKey().split(":"));
		}

		if(result.isEmpty()) MISSED_AT.put(cacheKey, System.currentTimeMillis());
		else FOUND.put(cacheKey, result);

		return result;
	}

	/** Lower case words with the season markers cut off, "Edgerunners 2nd Season" becomes "edgerunners". */
	static String base(String value) {
		return value.toLowerCase(Locale.ROOT)
				.replaceAll("(?i)\\b(season|part|cour)\\s*\\d+\\b", " ")
				.replaceAll("\\b\\d+(st|nd|rd|th)\\s+(season|part|cour)\\b", " ")
				.replaceAll("[^\\p{L}\\p{Nd}]+", " ")
				.replaceAll("\\s+\\d+$", "")
				.replaceAll("\\s+(ii|iii|iv)$", "")
				.trim();
	}

	/** 1 for the same name, a bit less when one contains most of the other. */
	static double similarity(@Nullable String a, @Nullable String b) {
		if(a == null || b == null || a.isBlank() || b.isBlank()) return 0;
		var x = base(a);
		var y = base(b);
		if(x.isEmpty() || y.isEmpty()) return 0;
		if(x.equals(y)) return 1;

		var shorter = x.length() <= y.length() ? x : y;
		var longer = x.length() <= y.length() ? y : x;
		if(longer.contains(shorter)) return .6 + .4 * shorter.length() / longer.length();

		var left = new HashSet<>(List.of(x.split(" ")));
		var right = new HashSet<>(List.of(y.split(" ")));
		var both = new HashSet<>(left);
		both.retainAll(right);
		var all = new ArrayList<>(left);
		all.addAll(right);
		return both.isEmpty() ? 0 : (double) both.size() / new HashSet<>(all).size();
	}

	private static String get(Context context, String path) throws Exception {
		var key = BuildConfig.TMDB_API_KEY;
		var url = "https://api.themoviedb.org/3" + path;

		if(key.length() > 60) return Net.get(context, url, Map.of("Authorization", "Bearer " + key, "Accept", "application/json"));
		return Net.get(context, url + (url.contains("?") ? "&" : "?") + "api_key=" + key);
	}
}
