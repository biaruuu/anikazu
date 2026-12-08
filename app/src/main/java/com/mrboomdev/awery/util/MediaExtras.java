package com.mrboomdev.awery.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.support.anivexa.DubList;
import com.mrboomdev.awery.extensions.support.anivexa.TitleLogo;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** What a Crunchyroll style card shows besides the poster: an age rating, "Dub | Sub" and the title artwork. */
public final class MediaExtras {
	public record Extras(@Nullable String logo, @Nullable String rating, @Nullable String audio) {}

	private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
	private static final Map<String, Extras> CACHE = new ConcurrentHashMap<>();
	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private static final Map<String, java.util.List<Consumer<Extras>>> WAITING = new java.util.HashMap<>();
	private static volatile boolean restored;

	private MediaExtras() {}

	private static java.io.File storeFile(Context context) {
		return new java.io.File(context.getFilesDir(), "media_extras.json");
	}

	/** Restores what was found on an earlier run, so the artwork is there as soon as the cards are. */
	private static synchronized void restore(Context context) {
		if(restored) return;
		restored = true;

		try {
			var file = storeFile(context);
			if(!file.isFile()) return;

			var json = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8));
			var keys = json.keys();

			while(keys.hasNext()) {
				var key = keys.next();
				var array = json.getJSONArray(key);
				CACHE.putIfAbsent(key, new Extras(
						array.isNull(0) ? null : array.getString(0),
						array.isNull(1) ? null : array.getString(1),
						array.isNull(2) ? null : array.getString(2)));
			}
		} catch(Throwable ignored) {}
	}

	private static synchronized void persist(Context context) {
		try {
			var json = new org.json.JSONObject();

			for(var entry : CACHE.entrySet()) {
				var value = entry.getValue();
				json.put(entry.getKey(), new org.json.JSONArray().put(value.logo()).put(value.rating()).put(value.audio()));
			}

			java.nio.file.Files.write(storeFile(context).toPath(), json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
		} catch(Throwable ignored) {}
	}

	/** Starts looking up the artwork of every card of a list at once, so nothing waits for the user to scroll. */
	public static void prefetch(@Nullable Iterable<? extends CatalogMedia> items) {
		if(items == null) return;

		var context = com.mrboomdev.awery.app.AweryLifecycle.getAnyContext();
		if(context == null) return;

		for(var item : items) {
			if(item != null) load(context, item, extras -> {});
		}
	}

	/** Something to show at once: the cached data, or a guess from the genres. */
	@NonNull
	public static Extras quick(@NonNull CatalogMedia media) {
		var known = cached(media);
		return known != null ? known : new Extras(null, estimate(media), "Subtitled");
	}

	@Nullable
	public static Extras cached(@NonNull CatalogMedia media) {
		var key = media.getTitle();
		return key == null ? null : CACHE.get(key);
	}

	/** The callback runs on the main thread. */
	public static void load(@NonNull Context context, @NonNull CatalogMedia media, @NonNull Consumer<Extras> callback) {
		var app = context.getApplicationContext();
		var key = media.getTitle();

		if(key == null) return;

		restore(app);
		var cached = CACHE.get(key);

		if(cached != null) {
			callback.accept(cached);
			return;
		}

		// Everyone asking for the same title shares one lookup
		synchronized(WAITING) {
			var waiting = WAITING.get(key);

			if(waiting != null) {
				waiting.add(callback);
				return;
			}

			var list = new java.util.ArrayList<Consumer<Extras>>();
			list.add(callback);
			WAITING.put(key, list);
		}

		POOL.execute(() -> {
			String logo = null, rating = null, audio = null;

			var titles = new java.util.ArrayList<String>();
			if(media.getTitle() != null) titles.add(media.getTitle());
			for(var title : media.titles) if(title != null && !titles.contains(title)) titles.add(title);

			// A failed request is not remembered, so one more try before giving up on the artwork
			for(int attempt = 0; attempt < 2 && logo == null; attempt++) {
				try { logo = TitleLogo.find(app, titles); } catch(Exception ignored) {}
				if(logo == null && attempt < 1) try { Thread.sleep(800L); } catch(InterruptedException ignored) {}
			}

			try { rating = TitleLogo.rating(app, titles); } catch(Exception ignored) {}
			// The MAL-Dubs list covers every server; without data the anime is subtitled only
			try { audio = DubList.label(app, media); } catch(Exception ignored) {}
			if(audio == null) audio = "Subtitled";

			if(rating == null) rating = estimate(media);

			var result = new Extras(logo, rating, audio);
			if(logo != null) {
				CACHE.put(key, result);
				persist(app);

				// Download the artwork now, so it is already there when the card shows it
				MAIN.post(() -> {
					try { com.bumptech.glide.Glide.with(app).load(result.logo()).override(400, 160).preload(400, 160); } catch(Throwable ignored) {}
				});
			}

			java.util.List<Consumer<Extras>> callbacks;
			synchronized(WAITING) { callbacks = WAITING.remove(key); }
			var done = callbacks;

			MAIN.post(() -> {
				if(done != null) for(var waiter : done) waiter.accept(result);
			});
		});
	}

	/** Without a TMDB rating, a rough guess from the genres so the badge is never empty. */
	@NonNull
	private static String estimate(@NonNull CatalogMedia media) {
		var genres = new StringBuilder();

		if(media.genres != null) for(var genre : media.genres) genres.append(genre.toLowerCase(Locale.ROOT)).append(',');

		var text = genres.toString();

		if(text.contains("hentai")) return "18+";
		if(text.contains("ecchi") || text.contains("horror") || text.contains("psychological")) return "16+";
		if(text.contains("thriller") || text.contains("mystery") || text.contains("action")) return "14+";
		return "12+";
	}
}
