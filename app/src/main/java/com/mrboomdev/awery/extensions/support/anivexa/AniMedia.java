package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Everything we need to know about a title in order to find it on a streaming site. Fetched from AniList.
 */
public final class AniMedia {
	private static final Map<String, AniMedia> cache = new ConcurrentHashMap<>();
	private static final String RELATION_FRAGMENT = "edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes}}}}}}}}}}}";

	final String id;
	@Nullable Integer idMal;
	final List<String> titles = new ArrayList<>();
	String status = "RELEASING", format;
	/** 0 means unknown */
	int episodes;
	/** AniList's own numbering: the next episode to air and when (epoch seconds). 0 means none */
	int nextEpisode;
	long nextAiringAt;
	int startYear, startMonth, startDay, duration;
	@Nullable String banner, cover;
	/** Episode number to {title, thumbnail} from AniList's streaming episodes. Often empty */
	final java.util.Map<Integer, String[]> streaming = new java.util.HashMap<>();
	long loadedAt;
	@Nullable String titleEnglish, titleRomaji;
	private Integer prequelOffset;

	private AniMedia(String id) {
		this.id = id;
	}

	static AniMedia load(Context context, String anilistId) throws Exception {
		var cached = cache.get(anilistId);
		// The airing schedule changes, so it isn't kept forever
		if(cached != null && System.currentTimeMillis() - cached.loadedAt < 10 * 60_000) return cached;

		JSONObject data;

		try {
			data = loadData(context, anilistId);
		} catch(Exception e) {
			// Older information is better than none while AniList is limiting requests
			if(cached != null) return cached;
			throw e;
		}

		return parse(anilistId, data);
	}

	/** Everything AniList knows for a Crunchyroll style "More Details" page. Blocking. */
	public static JSONObject details(Context context, int anilistId) throws Exception {
		var data = query(context, "query($id:Int){Media(id:$id,type:ANIME){season seasonYear source format status episodes duration averageScore genres studios(isMain:true){nodes{name}} startDate{year month day} endDate{year month day} nextAiringEpisode{episode airingAt} relations{edges{relationType(version:2) node{id type format title{english romaji}}}}}}", String.valueOf(anilistId));
		return data.getJSONObject("Media");
	}

	private static JSONObject loadData(Context context, String anilistId) throws Exception {
		return query(context, "query($id:Int){Media(id:$id,type:ANIME){id idMal title{english romaji native} status format episodes duration synonyms bannerImage coverImage{extraLarge} startDate{year month day} nextAiringEpisode{episode airingAt} streamingEpisodes{title thumbnail}}}", anilistId);
	}

	private static AniMedia parse(String anilistId, JSONObject data) throws Exception {
		var json = data.optJSONObject("Media");
		if(json == null) throw new Exception("AniList has no title with id " + anilistId);

		var media = new AniMedia(anilistId);
		media.idMal = json.isNull("idMal") ? null : json.optInt("idMal");
		media.status = json.optString("status", "RELEASING");
		media.format = json.isNull("format") ? null : json.optString("format");
		media.episodes = json.isNull("episodes") ? 0 : json.optInt("episodes");
		media.duration = json.isNull("duration") ? 0 : json.optInt("duration");
		media.banner = json.isNull("bannerImage") ? null : json.optString("bannerImage");
		media.loadedAt = System.currentTimeMillis();

		var coverJson = json.optJSONObject("coverImage");
		if(coverJson != null && !coverJson.isNull("extraLarge")) media.cover = coverJson.optString("extraLarge");

		var startDate = json.optJSONObject("startDate");

		if(startDate != null) {
			media.startYear = startDate.optInt("year");
			media.startMonth = startDate.optInt("month");
			media.startDay = startDate.optInt("day");
		}

		var next = json.optJSONObject("nextAiringEpisode");

		if(next != null) {
			media.nextEpisode = next.optInt("episode");
			media.nextAiringAt = next.optLong("airingAt");
		}

		var streamingJson = json.optJSONArray("streamingEpisodes");
		var numberPattern = java.util.regex.Pattern.compile("(?i)episode\\s*(\\d+)\\s*[-:–]?\\s*(.*)");

		for(int i = 0; streamingJson != null && i < streamingJson.length(); i++) {
			var item = streamingJson.optJSONObject(i);
			if(item == null) continue;

			var matcher = numberPattern.matcher(item.optString("title"));
			if(!matcher.find()) continue;

			var number = Integer.parseInt(matcher.group(1));
			var name = matcher.group(2).trim();
			media.streaming.putIfAbsent(number, new String[]{ name, item.isNull("thumbnail") ? null : item.optString("thumbnail") });
		}

		var titles = new LinkedHashSet<String>();
		var title = json.optJSONObject("title");

		if(title != null) {
			if(!title.isNull("english")) media.titleEnglish = title.optString("english");
			if(!title.isNull("romaji")) media.titleRomaji = title.optString("romaji");
		}

		if(title != null) {
			for(var key : new String[]{ "english", "romaji", "native" }) {
				if(!title.isNull(key) && !title.optString(key).isBlank()) titles.add(title.optString(key));
			}
		}

		var synonyms = json.optJSONArray("synonyms");

		if(synonyms != null) {
			for(int i = 0; i < synonyms.length(); i++) {
				var synonym = synonyms.optString(i);
				if(!synonym.isBlank()) titles.add(synonym);
			}
		}

		media.titles.addAll(titles);
		cache.put(anilistId, media);
		return media;
	}

	/**
	 * Sums up the episodes of all prequels. Some sites number a sequel's episodes continuing from the previous season.
	 */
	synchronized int getPrequelOffset(Context context) {
		if(prequelOffset != null) return prequelOffset;

		try {
			var data = query(context, "query($id:Int){Media(id:$id,type:ANIME){relations{" + RELATION_FRAGMENT + "}}}", id);
			var media = data.optJSONObject("Media");
			prequelOffset = computeOffset(media != null ? media.optJSONObject("relations") : null, 0);
		} catch(Exception e) {
			return 0;
		}

		return prequelOffset;
	}

	private static int computeOffset(@Nullable JSONObject relations, int depth) {
		if(relations == null || depth > 5) return 0;
		var edges = relations.optJSONArray("edges");
		if(edges == null) return 0;

		for(int i = 0; i < edges.length(); i++) {
			var edge = edges.optJSONObject(i);
			if(edge == null || !"PREQUEL".equals(edge.optString("relationType"))) continue;

			var node = edge.optJSONObject("node");
			if(node == null || !"ANIME".equals(node.optString("type"))) continue;

			var episodes = node.isNull("episodes") ? 0 : node.optInt("episodes");
			if(episodes < 5) continue;

			return episodes + computeOffset(node.optJSONObject("relations"), depth + 1);
		}

		return 0;
	}

	private static JSONObject query(Context context, String query, String id) throws Exception {
		var body = new JSONObject()
				.put("query", query)
				.put("variables", new JSONObject().put("id", Integer.parseInt(id)));

		Net.Result result = null;

		// AniList limits how often it can be asked. When it says "too many requests" wait a moment and ask again
		for(int attempt = 0; attempt < 4; attempt++) {
			result = Net.request(context, "https://graphql.anilist.co", Map.of(
					"Accept", "application/json"), body.toString());

			if(result.code() != 429) break;
			Thread.sleep(1500L * (attempt + 1));
		}

		if(result.code() != 200) throw new Exception("AniList responded with " + result.code());

		var json = new JSONObject(result.body());
		var errors = json.optJSONArray("errors");

		if(errors != null && errors.length() > 0) {
			throw new Exception("AniList: " + ((JSONObject) errors.get(0)).optString("message"));
		}

		return json.getJSONObject("data");
	}
}
