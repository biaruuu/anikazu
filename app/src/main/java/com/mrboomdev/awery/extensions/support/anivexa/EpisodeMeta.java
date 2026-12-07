package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.mrboomdev.awery.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Names, synopses, thumbnails, runtimes and air dates of episodes. Nothing here needs a streaming site, so an episode
 * list can be shown right away.
 * <p>Sources, best first: TMDB (when the build has a TMDB_API_KEY, like in KiroApp), Kitsu, MyAnimeList (Jikan), AniList.</p>
 */
final class EpisodeMeta {
	private static final Map<String, Map<Integer, Info>> cache = new HashMap<>();

	record Info(int number, @Nullable String title, @Nullable String image, @Nullable String overview, int minutes, long airMillis) {}

	private EpisodeMeta() {}

	@NonNull
	static Map<Integer, Info> load(Context context, AniMedia media) {
		synchronized(cache) {
			var cached = cache.get(media.id);
			if(cached != null) return cached;
		}

		var pool = Executors.newFixedThreadPool(3);
		var result = new TreeMap<Integer, Info>();

		try {
			var tmdb = pool.submit((Callable<Map<Integer, Info>>) () -> tmdb(context, media));
			var kitsu = pool.submit((Callable<Map<Integer, Info>>) () -> kitsu(context, media));
			var jikan = pool.submit((Callable<Map<Integer, Info>>) () -> jikan(context, media));

			// Don't wait for the slowest source. TMDB (the best one) gets a head start of a few seconds, once it has
			// answered, or once the fallbacks are in and it is late, the list is built from what is there
			var deadline = System.currentTimeMillis() + 6_000;
			var tmdbDeadline = System.currentTimeMillis() + 3_500;
			List<Map<Integer, Info>> layers = new ArrayList<>();
			var futures = List.of(tmdb, kitsu, jikan);

			for(int i = 0; i < futures.size(); i++) {
				var limit = i == 0 ? tmdbDeadline : deadline;

				try {
					layers.add(futures.get(i).get(Math.max(1, limit - System.currentTimeMillis()), TimeUnit.MILLISECONDS));
				} catch(Exception ignored) {
					layers.add(Map.of());
				}
			}

			// AniList's own episodes, small but instant
			var anilist = new HashMap<Integer, Info>();

			for(var entry : media.streaming.entrySet()) {
				var name = entry.getValue()[0];
				anilist.put(entry.getKey(), new Info(entry.getKey(), name == null || name.isBlank() ? null : name, entry.getValue()[1], null, 0, 0));
			}

			layers.add(anilist);

			for(var layer : layers) {
				for(var info : layer.values()) {
					var old = result.get(info.number());

					if(old == null) {
						result.put(info.number(), info);
						continue;
					}

					result.put(info.number(), new Info(info.number(),
							old.title() != null ? old.title() : info.title(),
							old.image() != null ? old.image() : info.image(),
							old.overview() != null ? old.overview() : info.overview(),
							old.minutes() > 0 ? old.minutes() : info.minutes(),
							old.airMillis() > 0 ? old.airMillis() : info.airMillis()));
				}
			}
		} finally {
			pool.shutdownNow();
		}

		synchronized(cache) {
			// A half empty result isn't worth keeping, the next visit can do better
			if(!result.isEmpty()) cache.put(media.id, result);
		}

		return result;
	}

	@Nullable
	private static String cleanTitle(@Nullable String title) {
		if(title == null) return null;
		var t = title.trim();
		return t.isEmpty() || t.matches("(?i)episode\\s*\\d+") ? null : t;
	}

	private static long parseDate(@Nullable String iso) {
		try {
			if(iso == null || iso.length() < 10) return 0;
			return LocalDate.parse(iso.substring(0, 10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
		} catch(Exception e) {
			return 0;
		}
	}

	// ------------------------------------------------------------------ Kitsu (no key needed)

	private static Map<Integer, Info> kitsu(Context context, AniMedia media) {
		var result = new HashMap<Integer, Info>();
		var headers = Map.of("Accept", "application/vnd.api+json");

		try {
			var mapping = new JSONObject(Net.get(context,
					"https://kitsu.io/api/edge/mappings?filter[externalSite]=anilist/anime&filter[externalId]=" + media.id + "&include=item", headers));

			var included = mapping.optJSONArray("included");
			if(included == null || included.length() == 0) return result;

			var kitsuId = included.getJSONObject(0).optString("id");
			var limit = media.episodes > 0 ? media.episodes : 200;

			for(int offset = 0; offset < limit && offset < 400; offset += 20) {
				var page = new JSONObject(Net.get(context,
						"https://kitsu.io/api/edge/anime/" + kitsuId + "/episodes?page[limit]=20&page[offset]=" + offset + "&sort=number", headers));

				var data = page.optJSONArray("data");
				if(data == null || data.length() == 0) break;

				for(int i = 0; i < data.length(); i++) {
					var attributes = data.getJSONObject(i).optJSONObject("attributes");
					if(attributes == null || attributes.isNull("number")) continue;

					var number = attributes.optInt("number");
					var thumbnail = attributes.optJSONObject("thumbnail");
					var synopsis = attributes.isNull("synopsis") ? null : attributes.optString("synopsis").trim();

					result.put(number, new Info(number,
							cleanTitle(attributes.isNull("canonicalTitle") ? null : attributes.optString("canonicalTitle")),
							thumbnail != null && !thumbnail.isNull("original") ? thumbnail.optString("original") : null,
							synopsis == null || synopsis.isEmpty() ? null : synopsis,
							attributes.isNull("length") ? 0 : attributes.optInt("length"),
							parseDate(attributes.isNull("airdate") ? null : attributes.optString("airdate"))));
				}

				if(data.length() < 20) break;
			}
		} catch(Exception ignored) {}

		return result;
	}

	// ------------------------------------------------------------------ Jikan / MyAnimeList

	private static Map<Integer, Info> jikan(Context context, AniMedia media) {
		var result = new HashMap<Integer, Info>();
		if(media.idMal == null) return result;

		try {
			for(int page = 1; page <= 6; page++) {
				var json = new JSONObject(Net.get(context, "https://api.jikan.moe/v4/anime/" + media.idMal + "/episodes?page=" + page));
				var data = json.optJSONArray("data");

				for(int i = 0; data != null && i < data.length(); i++) {
					var item = data.getJSONObject(i);
					var number = item.optInt("mal_id");

					result.put(number, new Info(number,
							cleanTitle(item.isNull("title") ? null : item.optString("title")), null, null, 0,
							parseDate(item.isNull("aired") ? null : item.optString("aired"))));
				}

				var pagination = json.optJSONObject("pagination");
				if(pagination == null || !pagination.optBoolean("has_next_page")) break;
				Thread.sleep(400);
			}
		} catch(Exception ignored) {}

		return result;
	}

	// ------------------------------------------------------------------ TMDB (optional, needs a key)

	private static String tmdbGet(Context context, String path) throws Exception {
		var key = BuildConfig.TMDB_API_KEY;
		var url = "https://api.themoviedb.org/3" + path;

		// A v4 "read access token" is a long JWT, a v3 key is 32 hex characters
		if(key.length() > 60) return Net.get(context, url, Map.of("Authorization", "Bearer " + key, "Accept", "application/json"));
		return Net.get(context, url + (url.contains("?") ? "&" : "?") + "api_key=" + key);
	}

	private static String baseName(String title) {
		return title.toLowerCase(java.util.Locale.ROOT)
				.replaceAll("(?i)\\b(season|part|cour)\\s*\\d+\\b", " ")
				.replaceAll("\\b\\d+(st|nd|rd|th)\\s+season\\b", " ")
				.replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
	}

	private static Map<Integer, Info> tmdb(Context context, AniMedia media) {
		var result = new HashMap<Integer, Info>();
		var key = BuildConfig.TMDB_API_KEY;
		if(key == null || key.isBlank() || "MOVIE".equals(media.format) || media.titles.isEmpty()) return result;

		try {
			int tvId = 0;

			for(var title : media.titles.subList(0, Math.min(3, media.titles.size()))) {
				var results = new JSONObject(tmdbGet(context, "/search/tv?query=" + URLEncoder.encode(baseName(title), "UTF-8"))).optJSONArray("results");
				if(results == null) continue;

				var wanted = baseName(title);

				for(int i = 0; i < Math.min(5, results.length()); i++) {
					var item = results.getJSONObject(i);
					var name = baseName(item.optString("name"));
					var original = baseName(item.optString("original_name"));

					if(name.equals(wanted) || original.equals(wanted) || name.contains(wanted) || wanted.contains(name)) {
						tvId = item.optInt("id");
						break;
					}
				}

				if(tvId != 0) break;
			}

			if(tvId == 0) return result;

			var start = media.startYear > 0
					? LocalDate.of(media.startYear, Math.max(1, media.startMonth), Math.max(1, media.startDay)) : null;

			var seasons = new JSONObject(tmdbGet(context, "/tv/" + tvId)).optJSONArray("seasons");
			int chosen = -1;
			LocalDate chosenDate = null;

			// The last season that began on or before this anime started
			for(int i = 0; seasons != null && i < seasons.length(); i++) {
				var season = seasons.getJSONObject(i);
				if(season.optInt("season_number") <= 0) continue;

				LocalDate air = null;

				try {
					if(!season.isNull("air_date")) air = LocalDate.parse(season.optString("air_date"));
				} catch(Exception ignored) {}

				if(chosen == -1) {
					chosen = season.optInt("season_number");
					chosenDate = air;
				}

				if(start != null && air != null && !air.isAfter(start.plusDays(45))
						&& (chosenDate == null || !chosenDate.isAfter(air))) {
					chosen = season.optInt("season_number");
					chosenDate = air;
				}
			}

			if(chosen < 0) return result;

			JSONArray episodes = new JSONObject(tmdbGet(context, "/tv/" + tvId + "/season/" + chosen)).optJSONArray("episodes");
			int limit = media.episodes > 0 ? media.episodes : Integer.MAX_VALUE;
			int number = 0;

			for(int i = 0; episodes != null && i < episodes.length() && number < limit; i++) {
				var episode = episodes.getJSONObject(i);
				LocalDate air = null;

				try {
					if(!episode.isNull("air_date") && !episode.optString("air_date").isBlank()) air = LocalDate.parse(episode.optString("air_date"));
				} catch(Exception ignored) {}

				// Split seasons ("Part 2") start part-way through the TMDB season
				if(start != null && air != null && air.isBefore(start.minusDays(14))) continue;

				number++;
				var still = episode.isNull("still_path") ? "" : episode.optString("still_path");
				var overview = episode.optString("overview", "").trim();

				result.put(number, new Info(number,
						cleanTitle(episode.optString("name")),
						still.isEmpty() ? null : "https://image.tmdb.org/t/p/w300" + still,
						overview.isEmpty() ? null : overview,
						episode.isNull("runtime") ? 0 : episode.optInt("runtime"),
						air == null ? 0 : air.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()));
			}
		} catch(Exception ignored) {}

		return result;
	}
}
