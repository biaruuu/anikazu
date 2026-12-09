package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which languages an anime is offered in, from Kitsu's streaming links: each link lists the {@code dubs} and
 * {@code subs} language codes of that service. No key needed. The answer is remembered for the session.
 */
public final class KitsuAudio {
	/** English dub / English subtitles found on any streaming link. Both false also means "Kitsu knows nothing". */
	public record Result(boolean englishDub, boolean englishSub, boolean known) {}

	private static final Map<String, Result> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, String> HEADERS = Map.of("Accept", "application/vnd.api+json");

	private KitsuAudio() {}

	/** @param site "anilist/anime" or "myanimelist/anime". Blocking, call it off the main thread. Null when Kitsu could not be reached. */
	public static Result find(Context context, String site, String externalId) {
		var key = site + ":" + externalId;
		var cached = CACHE.get(key);
		if(cached != null) return cached;

		try {
			var mapping = new JSONObject(Net.get(context,
					"https://kitsu.io/api/edge/mappings?filter[externalSite]=" + site + "&filter[externalId]=" + externalId + "&include=item", HEADERS));

			var included = mapping.optJSONArray("included");

			if(included == null || included.length() == 0) {
				var none = new Result(false, false, false);
				CACHE.put(key, none);
				return none;
			}

			var kitsuId = included.getJSONObject(0).optString("id");
			var links = new JSONObject(Net.get(context,
					"https://kitsu.io/api/edge/anime/" + kitsuId + "/streaming-links?page[limit]=20", HEADERS));

			boolean dub = false, sub = false, any = false;
			var data = links.optJSONArray("data");

			for(int i = 0; data != null && i < data.length(); i++) {
				var attributes = data.getJSONObject(i).optJSONObject("attributes");
				if(attributes == null) continue;

				any = true;
				dub |= has(attributes, "dubs");
				sub |= has(attributes, "subs");
			}

			var result = new Result(dub, sub, any);
			CACHE.put(key, result);
			return result;
		} catch(Exception e) {
			// Not remembered, so the next card tries again
			return null;
		}
	}

	private static boolean has(JSONObject attributes, String name) {
		var list = attributes.optJSONArray(name);

		for(int i = 0; list != null && i < list.length(); i++) {
			var code = list.optString(i, "").toLowerCase(Locale.ROOT);
			if(code.equals("en") || code.startsWith("en-") || code.equals("eng") || code.equals("english")) return true;
		}

		return false;
	}
}
