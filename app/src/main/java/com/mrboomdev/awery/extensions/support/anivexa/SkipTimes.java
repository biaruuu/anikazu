package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Intro, outro and recap times of an episode, from AniSkip. They are keyed by the MyAnimeList id of the exact season
 * and the episode number, so they can't belong to another season.
 */
public final class SkipTimes {
	private static final Map<String, List<Segment>> CACHE = new ConcurrentHashMap<>();

	private SkipTimes() {}

	/** @param label what the button says, e.g. "Skip Intro". Times are in seconds. */
	public record Segment(String label, double start, double end) {}

	/** Blocking, call it off the main thread. Returns an empty list when nothing is known. */
	public static List<Segment> fetch(Context context, String anilistId, int number) {
		var key = anilistId + ":" + number;
		var cached = CACHE.get(key);
		if(cached != null) return cached;

		var result = new ArrayList<Segment>();

		try {
			var media = AniMedia.load(context, anilistId);

			if(media.idMal != null && media.idMal > 0) {
				var url = "https://api.aniskip.com/v2/skip-times/" + media.idMal + "/" + number
						+ "?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=0";
				var response = Net.request(context, url, Map.of("Accept", "application/json"), null);

				if(response.code() == 200) {
					var results = new JSONObject(response.body()).optJSONArray("results");

					for(int i = 0; results != null && i < results.length(); i++) {
						var item = results.optJSONObject(i);
						var interval = item != null ? item.optJSONObject("interval") : null;
						if(interval == null) continue;

						var start = interval.optDouble("startTime", -1);
						var end = interval.optDouble("endTime", -1);
						if(start < 0 || end <= start) continue;

						var type = item.optString("skipType", "");
						var label = type.contains("ed") ? "Skip Outro" : type.equals("recap") ? "Skip Recap" : "Skip Intro";
						result.add(new Segment(label, start, end));
					}
				}
			}

			CACHE.put(key, List.copyOf(result));
		} catch(Exception ignored) {
			// Not cached, so it is tried again next time
		}

		return result;
	}
}
