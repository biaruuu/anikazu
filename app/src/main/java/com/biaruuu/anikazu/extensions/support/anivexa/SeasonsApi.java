package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.anikazu.extensions.data.CatalogMedia;
import com.biaruuu.anikazu.data.Constants;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds every season of a franchise (seasons, parts, movies, ONAs) by walking the PREQUEL and SEQUEL
 * links on AniList in both directions, one batched request per level. Blocking, never call it on the UI thread.
 */
public final class SeasonsApi {
	private static final int MAX_ENTRIES = 40, MAX_ROUNDS = 12;
	private static final Map<Integer, List<Season>> cache = new HashMap<>();

	private SeasonsApi() {}

	public record Season(int id, String title, @Nullable String cover, @Nullable String format,
	                     int episodes, int sortKey, @Nullable String status) {}

	@NonNull
	public static List<Season> load(Context context, int startId) throws Exception {
		synchronized(cache) {
			var cached = cache.get(startId);
			if(cached != null) return cached;
		}

		var shown = new HashMap<Integer, Season>();
		Set<Integer> seen = new LinkedHashSet<>();
		List<Integer> frontier = new ArrayList<>();
		frontier.add(startId);
		seen.add(startId);

		for(int round = 0; round < MAX_ROUNDS && !frontier.isEmpty(); round++) {
			var query = new StringBuilder("query {");

			for(int i = 0; i < frontier.size(); i++) {
				query.append(" a").append(i).append(": Media(id: ").append(frontier.get(i))
						.append(", type: ANIME) { id format status episodes title { romaji english }")
						.append(" coverImage { large } startDate { year month day }")
						.append(" relations { edges { relationType(version: 2) node { id type } } } }");
			}

			query.append(" }");

			var data = post(context, query.toString());
			var next = new ArrayList<Integer>();

			for(int i = 0; data != null && i < frontier.size(); i++) {
				var media = data.optJSONObject("a" + i);
				if(media == null) continue;

				var id = media.optInt("id");
				var format = media.isNull("format") ? "" : media.optString("format");

				if(id == startId || format.equals("TV") || format.equals("TV_SHORT") || format.equals("ONA")
						|| format.equals("MOVIE") || format.equals("OVA") || format.equals("SPECIAL")) {
					shown.put(id, toSeason(media, format));
				}

				var relations = media.optJSONObject("relations");
				var edges = relations != null ? relations.optJSONArray("edges") : null;

				for(int e = 0; edges != null && e < edges.length(); e++) {
					var edge = edges.optJSONObject(e);
					var node = edge != null ? edge.optJSONObject("node") : null;
					if(node == null || !"ANIME".equals(node.optString("type"))) continue;

					var type = edge.optString("relationType");
					var nodeId = node.optInt("id");

					// Seasons, but also the OVAs, specials and movies that are told next to them
					if(("PREQUEL".equals(type) || "SEQUEL".equals(type) || "SIDE_STORY".equals(type) || "PARENT".equals(type))
							&& seen.size() < MAX_ENTRIES && seen.add(nodeId)) {
						next.add(nodeId);
					}
				}
			}

			frontier = next;
		}

		var list = new ArrayList<>(shown.values());

		list.sort((a, b) -> {
			var ka = a.sortKey() == 0 ? Integer.MAX_VALUE : a.sortKey();
			var kb = b.sortKey() == 0 ? Integer.MAX_VALUE : b.sortKey();
			return Integer.compare(ka, kb);
		});

		synchronized(cache) {
			cache.put(startId, list);
		}

		return list;
	}

	/** Titles people also liked, best rated first. For the "More Like This" tab. */
	@NonNull
	public static List<Season> loadSimilar(Context context, int id) throws Exception {
		var data = post(context, "query { m: Media(id: " + id + ", type: ANIME) { recommendations(sort: RATING_DESC, perPage: 30) {"
				+ " nodes { mediaRecommendation { id format status episodes title { romaji english }"
				+ " coverImage { extraLarge large } startDate { year month day } } } } } }");

		var media = data != null ? data.optJSONObject("m") : null;
		var recommendations = media != null ? media.optJSONObject("recommendations") : null;
		var nodes = recommendations != null ? recommendations.optJSONArray("nodes") : null;
		var list = new ArrayList<Season>();

		for(int i = 0; nodes != null && i < nodes.length(); i++) {
			var node = nodes.optJSONObject(i);
			var item = node != null ? node.optJSONObject("mediaRecommendation") : null;
			if(item == null) continue;

			var format = item.isNull("format") ? "" : item.optString("format");
			var season = toSeason(item, format);
			var cover = item.optJSONObject("coverImage");

			// The big cover, these are shown as posters
			if(cover != null && !cover.isNull("extraLarge")) {
				season = new Season(season.id(), season.title(), cover.optString("extraLarge"), season.format(),
						season.episodes(), season.sortKey(), season.status());
			}

			list.add(season);
		}

		return list;
	}

	/**
	 * Loads everything the info screen needs, so a season can be opened as a regular media.
	 */
	@NonNull
	public static CatalogMedia loadMedia(Context context, int id) throws Exception {
		var data = post(context, "query { m: Media(id: " + id + ", type: ANIME) { id description bannerImage status genres averageScore episodes duration countryOfOrigin isAdult"
				+ " startDate { year month day } coverImage { extraLarge large medium }"
				+ " title { romaji(stylised: false) english(stylised: false) native(stylised: false) } } }");

		var json = data != null ? data.optJSONObject("m") : null;
		if(json == null) throw new Exception("AniList has no title with id " + id);

		var media = new CatalogMedia(Constants.ANILIST_CATALOG_ITEM_ID_PREFIX + id);
		media.setId("anilist", String.valueOf(id));
		media.description = json.isNull("description") ? null : json.optString("description");
		media.banner = json.isNull("bannerImage") ? null : json.optString("bannerImage");
		media.country = json.isNull("countryOfOrigin") ? null : json.optString("countryOfOrigin");
		media.ageRating = json.optBoolean("isAdult") ? "R" : null;
		if(!json.isNull("duration")) media.duration = json.optInt("duration");
		if(!json.isNull("episodes")) media.episodesCount = json.optInt("episodes");
		if(!json.isNull("averageScore")) media.averageScore = json.optInt("averageScore") / 10f;

		var genres = new ArrayList<String>();
		var genresJson = json.optJSONArray("genres");
		for(int i = 0; genresJson != null && i < genresJson.length(); i++) genres.add(genresJson.optString(i));
		media.genres = genres;
		media.tags = new ArrayList<>();

		var title = json.optJSONObject("title");

		if(title != null) {
			for(var key : new String[]{ "english", "romaji", "native" }) {
				if(!title.isNull(key) && !title.optString(key).isBlank()) media.titles.add(title.optString(key));
			}
		}

		var date = json.optJSONObject("startDate");

		if(date != null && !date.isNull("year")) {
			media.releaseDate = java.util.Calendar.getInstance();
			media.releaseDate.set(java.util.Calendar.YEAR, date.optInt("year"));
			if(!date.isNull("month")) media.releaseDate.set(java.util.Calendar.MONTH, date.optInt("month") - 1);
			if(!date.isNull("day")) media.releaseDate.set(java.util.Calendar.DAY_OF_MONTH, date.optInt("day"));
		}

		media.status = switch(json.optString("status")) {
			case "RELEASING" -> CatalogMedia.MediaStatus.ONGOING;
			case "FINISHED" -> CatalogMedia.MediaStatus.COMPLETED;
			case "HIATUS" -> CatalogMedia.MediaStatus.PAUSED;
			case "CANCELLED" -> CatalogMedia.MediaStatus.CANCELLED;
			default -> CatalogMedia.MediaStatus.COMING_SOON;
		};

		var cover = json.optJSONObject("coverImage");

		if(cover != null) {
			media.poster.medium = cover.isNull("medium") ? null : cover.optString("medium");
			media.poster.large = cover.isNull("large") ? null : cover.optString("large");
			media.poster.extraLarge = cover.isNull("extraLarge") ? null : cover.optString("extraLarge");
		}

		return media;
	}

	/**
	 * @return A YouTube video id of the trailer, or null when there is none
	 */
	public record Airing(int episode, long airingAtSeconds) {}

	/** The next episode to air and when, or null when the show isn't airing. */
	@Nullable
	public static Airing loadNextAiring(Context context, int id) {
		try {
			var info = AniMedia.load(context, String.valueOf(id));
			return info.nextEpisode > 0 && info.nextAiringAt > 0 ? new Airing(info.nextEpisode, info.nextAiringAt) : null;
		} catch(Exception e) {
			return null;
		}
	}

	@Nullable
	public static String loadTrailer(Context context, int id) {
		try {
			var data = post(context, "query { m: Media(id: " + id + ", type: ANIME) { trailer { id site } } }");
			var media = data != null ? data.optJSONObject("m") : null;
			var trailer = media != null ? media.optJSONObject("trailer") : null;

			if(trailer == null || !"youtube".equalsIgnoreCase(trailer.optString("site"))) return null;
			var videoId = trailer.optString("id");
			return videoId.matches("[A-Za-z0-9_-]{6,20}") ? videoId : null;
		} catch(Exception e) {
			return null;
		}
	}

	private static Season toSeason(@NonNull JSONObject media, String format) {
		var title = media.optJSONObject("title");
		var name = title != null && !title.isNull("english") ? title.optString("english") : "";

		if(name.isEmpty() && title != null && !title.isNull("romaji")) name = title.optString("romaji");
		if(name.isEmpty()) name = "Untitled";

		var date = media.optJSONObject("startDate");
		var sortKey = (date == null || date.isNull("year")) ? 0
				: date.optInt("year") * 10000 + date.optInt("month") * 100 + date.optInt("day");

		var cover = media.optJSONObject("coverImage");

		return new Season(
				media.optInt("id"), name,
				cover != null && !cover.isNull("large") ? cover.optString("large") : null,
				format.isEmpty() ? null : format,
				media.isNull("episodes") ? 0 : media.optInt("episodes"),
				sortKey,
				media.isNull("status") ? null : media.optString("status"));
	}

	@Nullable
	private static JSONObject post(Context context, String query) throws Exception {
		var body = new JSONObject().put("query", query);

		var result = Net.request(context, "https://graphql.anilist.co", Map.of("Accept", "application/json"), body.toString());

		// AniList answers 404 with partial data when a single id is missing, the data is still usable
		if((result.code() < 200 || result.code() >= 300) && !result.body().contains("\"data\"")) {
			throw new Exception("AniList responded with " + result.code());
		}

		return new JSONObject(result.body()).optJSONObject("data");
	}
}
