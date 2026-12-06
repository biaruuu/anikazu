package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.Nullable;

import com.mrboomdev.awery.BuildConfig;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The transparent title logo of an anime (the stylised name that sits on a streaming service's hero), from TMDB.
 * It needs a TMDB_API_KEY in the build. Without one, or when no logo exists, it returns null and the plain title is shown.
 */
public final class TitleLogo {
	private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
	private static final String NONE = "";

	private TitleLogo() {}

	/** Blocking, call it off the main thread. */
	@Nullable
	public static String find(Context context, @Nullable String title) {
		var key = BuildConfig.TMDB_API_KEY;
		if(key == null || key.isBlank() || title == null || title.isBlank()) return null;

		var cached = CACHE.get(title);
		if(cached != null) return cached.isEmpty() ? null : cached;

		String found = null;

		try {
			var wanted = normalize(title);
			var results = new JSONObject(get(context, "/search/tv?query=" + URLEncoder.encode(title, "UTF-8"))).optJSONArray("results");
			int id = 0;

			for(int i = 0; results != null && i < Math.min(6, results.length()); i++) {
				var item = results.getJSONObject(i);
				var name = normalize(item.optString("name"));
				var original = normalize(item.optString("original_name"));

				// Exact names only, a wrong logo is worse than none
				if(name.equals(wanted) || original.equals(wanted)) {
					id = item.optInt("id");
					break;
				}
			}

			if(id > 0) {
				var images = new JSONObject(get(context, "/tv/" + id + "/images?include_image_language=en,null")).optJSONArray("logos");
				double best = -1;

				for(int i = 0; images != null && i < images.length(); i++) {
					var logo = images.getJSONObject(i);
					var path = logo.optString("file_path", "");
					if(path.isEmpty() || path.endsWith(".svg")) continue;

					// English first, then the best voted and the widest
					var language = logo.optString("iso_639_1", "");
					double score = ("en".equals(language) ? 100 : 0) + logo.optDouble("vote_average", 0) * 3
							+ Math.min(logo.optDouble("width", 0), 1000) / 1000;

					if(score > best) {
						best = score;
						found = "https://image.tmdb.org/t/p/w500" + path;
					}
				}
			}
		} catch(Exception ignored) {
			return null; // Not cached, tried again next time
		}

		CACHE.put(title, found == null ? NONE : found);
		return found;
	}

	private static String normalize(String value) {
		return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
	}

	private static String get(Context context, String path) throws Exception {
		var key = BuildConfig.TMDB_API_KEY;
		var url = "https://api.themoviedb.org/3" + path;

		if(key.length() > 60) return Net.get(context, url, Map.of("Authorization", "Bearer " + key, "Accept", "application/json"));
		return Net.get(context, url + (url.contains("?") ? "&" : "?") + "api_key=" + key);
	}
}
