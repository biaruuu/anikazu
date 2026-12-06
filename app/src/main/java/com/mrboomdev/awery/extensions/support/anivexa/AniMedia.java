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
final class AniMedia {
	private static final Map<String, AniMedia> cache = new ConcurrentHashMap<>();
	private static final String RELATION_FRAGMENT = "edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes relations{edges{relationType(version:2) node{id type episodes}}}}}}}}}}}";

	final String id;
	@Nullable Integer idMal;
	final List<String> titles = new ArrayList<>();
	String status = "RELEASING", format;
	/** 0 means unknown */
	int episodes;
	private Integer prequelOffset;

	private AniMedia(String id) {
		this.id = id;
	}

	static AniMedia load(Context context, String anilistId) throws Exception {
		var cached = cache.get(anilistId);
		if(cached != null) return cached;

		var data = query(context, "query($id:Int){Media(id:$id,type:ANIME){id idMal title{english romaji native} status format episodes synonyms}}", anilistId);
		var json = data.optJSONObject("Media");
		if(json == null) throw new Exception("AniList has no title with id " + anilistId);

		var media = new AniMedia(anilistId);
		media.idMal = json.isNull("idMal") ? null : json.optInt("idMal");
		media.status = json.optString("status", "RELEASING");
		media.format = json.isNull("format") ? null : json.optString("format");
		media.episodes = json.isNull("episodes") ? 0 : json.optInt("episodes");

		var titles = new LinkedHashSet<String>();
		var title = json.optJSONObject("title");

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

		var result = Net.request(context, "https://graphql.anilist.co", Map.of(
				"Accept", "application/json"), body.toString());

		if(result.code() != 200) throw new Exception("AniList responded with " + result.code());

		var json = new JSONObject(result.body());
		var errors = json.optJSONArray("errors");

		if(errors != null && errors.length() > 0) {
			throw new Exception("AniList: " + ((JSONObject) errors.get(0)).optString("message"));
		}

		return json.getJSONObject("data");
	}
}
