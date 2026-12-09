package com.biaruuu.anikazu.extensions.support.anivexa;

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

	/**
	 * Blocking, call it off the main thread. Returns an empty list when nothing is known.
	 *
	 * @param duration the real length of the video in seconds, or 0 when unknown. Times made for a clearly different cut
	 *                 (another length) are dropped, because they would land in the wrong place.
	 */
	public static List<Segment> fetch(Context context, String anilistId, int number, double duration) {
		var key = anilistId + ":" + number + ":" + Math.round(duration / 10);
		var cached = CACHE.get(key);
		if(cached != null) return cached;

		var result = new ArrayList<Segment>();
		boolean answered = false;

		try {
			var media = AniMedia.load(context, anilistId);

			if(media.idMal != null && media.idMal > 0) {
				var url = "https://api.aniskip.com/v2/skip-times/" + media.idMal + "/" + number
						+ "?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=0";

				for(int attempt = 0; attempt < 2 && !answered; attempt++) {
					var response = Net.request(context, url, Map.of("Accept", "application/json"), null);

					if(response.code() == 200 || response.code() == 404) {
						answered = true;
						if(response.code() == 200) parse(response.body(), duration, result);
					}
				}
			}
		} catch(Exception ignored) {
			// Not cached, so it is tried again next time
		}

		merge(result, duration);
		var finished = List.copyOf(result);
		if(answered) CACHE.put(key, finished);
		return finished;
	}

	private static void parse(String body, double duration, List<Segment> out) throws Exception {
		var results = new JSONObject(body).optJSONArray("results");

		for(int i = 0; results != null && i < results.length(); i++) {
			var item = results.optJSONObject(i);
			var interval = item != null ? item.optJSONObject("interval") : null;
			if(interval == null) continue;

			var start = interval.optDouble("startTime", -1);
			var end = interval.optDouble("endTime", -1);
			if(start < 0 || end - start < 5 || end - start > 400) continue;

			// Submitted for a different cut of the episode, the times would be off
			var length = item.optDouble("episodeLength", 0);
			if(duration > 0 && length > 0 && Math.abs(length - duration) > 25) continue;

			var type = item.optString("skipType", "");
			var label = type.contains("ed") ? "Skip Outro" : type.equals("recap") ? "Skip Recap" : "Skip Intro";
			out.add(new Segment(label, start, end));
		}
	}

	/** Sorts, clamps to the video and drops duplicates or overlaps (the first listed one of a kind wins). */
	private static void merge(List<Segment> list, double duration) {
		list.sort(java.util.Comparator.comparingDouble(Segment::start));
		var kept = new ArrayList<Segment>();

		for(var segment : list) {
			var end = duration > 0 ? Math.min(segment.end(), duration) : segment.end();
			if(end - segment.start() < 5) continue;

			var last = kept.isEmpty() ? null : kept.get(kept.size() - 1);
			if(last != null && segment.start() < last.end()) continue;

			// An intro can't start in the last third and an outro can't start in the first third
			if(duration > 0) {
				if(segment.label().equals("Skip Intro") && segment.start() > duration * .66) continue;
				if(segment.label().equals("Skip Outro") && segment.start() < duration * .33) continue;
			}

			kept.add(new Segment(segment.label(), segment.start(), end));
		}

		list.clear();
		list.addAll(kept);
	}
}
