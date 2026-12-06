package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.mrboomdev.awery.BuildConfig;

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

		var cacheKey = titles.get(0);
		var cached = CACHE.get(cacheKey);
		if(cached != null) return cached.isEmpty() ? null : cached;

		String found = null;

		try {
			var tried = new HashSet<String>();
			String bestType = null;
			int bestId = 0;
			double bestScore = 0;

			for(var title : titles.subList(0, Math.min(5, titles.size()))) {
				if(title == null || title.isBlank() || !tried.add(base(title))) continue;

				var results = new JSONObject(get(context, "/search/multi?query=" + URLEncoder.encode(title, "UTF-8")))
						.optJSONArray("results");

				for(int i = 0; results != null && i < Math.min(8, results.length()); i++) {
					var item = results.getJSONObject(i);
					var type = item.optString("media_type");
					if(!type.equals("tv") && !type.equals("movie")) continue;

					var score = 0.0;

					// Compare against every title we know, the English one is often how TMDB names it
					for(var wanted : titles) {
						score = Math.max(score, similarity(wanted, item.optString("name", item.optString("title"))));
						score = Math.max(score, similarity(wanted, item.optString("original_name", item.optString("original_title"))));
					}

					if(score > bestScore) {
						bestScore = score;
						bestId = item.optInt("id");
						bestType = type;
					}
				}

				if(bestScore >= 1) break;
			}

			// A wrong logo is worse than none, so a weak match is refused
			if(bestId > 0 && bestScore >= .75) {
				var images = new JSONObject(get(context, "/" + bestType + "/" + bestId + "/images?include_image_language=en,null,ja"))
						.optJSONArray("logos");
				double best = -1;

				for(int i = 0; images != null && i < images.length(); i++) {
					var logo = images.getJSONObject(i);
					var path = logo.optString("file_path", "");
					if(path.isEmpty() || path.endsWith(".svg")) continue;

					var language = logo.optString("iso_639_1", "");
					double score = ("en".equals(language) ? 100 : language.isEmpty() || "null".equals(language) ? 50 : 0)
							+ logo.optDouble("vote_average", 0) * 3 + Math.min(logo.optDouble("width", 0), 2000) / 1000;

					if(score > best) {
						best = score;
						found = "https://image.tmdb.org/t/p/w780" + path;
					}
				}
			}

			Log.d(TAG, "Logo for \"" + cacheKey + "\": " + found + " (match " + bestScore + ")");
		} catch(Exception e) {
			Log.w(TAG, "Failed to find a logo for \"" + cacheKey + "\"", e);
			return null; // Not cached, tried again next time
		}

		CACHE.put(cacheKey, found == null ? NONE : found);
		return found;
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
