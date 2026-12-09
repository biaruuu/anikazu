package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.biaruuu.anikazu.extensions.data.CatalogMedia;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which anime have an English dub, from the community list of the MAL-Dubs project (MyAnimeList ids).
 * The list is downloaded when needed and kept for a day, it is not bundled with the app.
 * https://github.com/MAL-Dubs/MAL-Dubs
 */
public final class DubList {
	private static final String TAG = "DubList";
	private static final String URL = "https://raw.githubusercontent.com/MAL-Dubs/MAL-Dubs/main/data/dubInfo.json";
	private static final long MAX_AGE = 24L * 60 * 60 * 1000;

	private static volatile Set<Integer> dubbed, incomplete;
	private static volatile long loadedAt;

	private DubList() {}

	private static final Map<String, Integer> MAL = new ConcurrentHashMap<>();

	/** Same as {@link #label(Context, int)}, finding the MyAnimeList id of the media first. Blocking. */
	@Nullable
	public static String label(Context context, CatalogMedia media) {
		int mal = 0;
		String anilist = null;

		try {
			var direct = media.getId("mal");
			anilist = media.getId("anilist");

			if(direct != null && direct.matches("\\d+")) mal = Integer.parseInt(direct);
			else if(anilist != null) {
				var known = MAL.get(anilist);

				if(known == null) {
					var info = AniMedia.load(context, anilist);
					known = info.idMal != null ? info.idMal : 0;
					MAL.put(anilist, known);
				}

				mal = known;
			}
		} catch(Exception ignored) {}

		var base = mal > 0 ? label(context, mal) : null;

		// Kitsu's streaming links add the dubs the community list does not have yet
		KitsuAudio.Result kitsu = null;

		if(anilist != null && anilist.matches("\\d+")) kitsu = KitsuAudio.find(context, "anilist/anime", anilist);
		else if(mal > 0) kitsu = KitsuAudio.find(context, "myanimelist/anime", String.valueOf(mal));

		if(kitsu != null && kitsu.englishDub() && (base == null || base.equals("Subtitled"))) return "Dub | Sub";
		return base;
	}

	/** "Dub | Sub", "Partial Dub | Sub" or "Subtitled". Null when the list could not be loaded. Blocking. */
	@Nullable
	public static String label(Context context, int malId) {
		if(malId <= 0 || !ensure(context)) return null;
		if(dubbed.contains(malId)) return "Dub | Sub";
		if(incomplete.contains(malId)) return "Partial Dub | Sub";
		return "Subtitled";
	}

	private static synchronized boolean ensure(Context context) {
		if(dubbed != null && System.currentTimeMillis() - loadedAt < MAX_AGE) return true;

		var file = new File(context.getCacheDir(), "dubInfo.json");
		String body = null;

		try {
			if(!file.exists() || System.currentTimeMillis() - file.lastModified() > MAX_AGE) {
				body = Net.get(context, URL);
				if(body != null && body.contains("\"dubbed\"")) Files.write(file.toPath(), body.getBytes(StandardCharsets.UTF_8));
				else body = null;
			}

			// A stale copy still beats nothing when the download failed
			if(body == null && file.exists()) body = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
			if(body == null) return dubbed != null;

			var json = new JSONObject(body);
			dubbed = read(json, "dubbed");
			incomplete = read(json, "incomplete");
			loadedAt = System.currentTimeMillis();
			return true;
		} catch(Exception e) {
			Log.w(TAG, "Failed to load the dub list", e);
			return dubbed != null;
		}
	}

	private static Set<Integer> read(JSONObject json, String key) {
		var set = new HashSet<Integer>();
		var array = json.optJSONArray(key);
		for(int i = 0; array != null && i < array.length(); i++) set.add(array.optInt(i));
		return set;
	}
}
