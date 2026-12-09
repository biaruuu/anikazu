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

	// Cards that are on screen are served first, the background warm up uses its own threads
	private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
	private static final ExecutorService WARMUP = Executors.newFixedThreadPool(2);
	private static final Map<String, Extras> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Job> WAITING = new ConcurrentHashMap<>();

	/** One lookup per title. Whoever gets a free thread first runs it; the others only wait for the answer */
	private static final class Job {
		final java.util.List<Consumer<Extras>> callbacks = new java.util.ArrayList<>();
		final java.util.concurrent.atomic.AtomicBoolean claimed = new java.util.concurrent.atomic.AtomicBoolean();
		boolean done;
	}
	private static volatile boolean diskLoaded;
	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private MediaExtras() {}

	private static android.content.SharedPreferences prefs(Context context) {
		return context.getSharedPreferences("media_extras", Context.MODE_PRIVATE);
	}

	/** Logos found in earlier sessions are available at once when the app opens */
	private static void loadDisk(Context context) {
		if(diskLoaded) return;

		synchronized(MediaExtras.class) {
			if(diskLoaded) return;

			try {
				for(var entry : prefs(context).getAll().entrySet()) {
					if(!(entry.getValue() instanceof String value)) continue;
					var parts = value.split("\t", -1);
					if(parts.length < 3 || parts[0].isEmpty()) continue;
					CACHE.put(entry.getKey(), new Extras(parts[0], parts[1].isEmpty() ? null : parts[1], parts[2].isEmpty() ? null : parts[2]));
				}
			} catch(Exception ignored) {}

			diskLoaded = true;
		}
	}

	private static void saveDisk(Context context, String key, Extras extras) {
		try {
			prefs(context).edit().putString(key, extras.logo() + "\t" + (extras.rating() == null ? "" : extras.rating())
					+ "\t" + (extras.audio() == null ? "" : extras.audio())).apply();
		} catch(Exception ignored) {}
	}

	/** Looks the first cards of a list up in the background, so the artwork is ready before they scroll into view */
	public static void prefetch(@Nullable java.util.Collection<? extends CatalogMedia> items) {
		if(items == null || items.isEmpty()) return;

		Context app;

		try { app = com.mrboomdev.awery.app.AweryLifecycle.getAppContext(); } catch(Throwable t) { return; }
		if(app == null) return;

		var context = app.getApplicationContext();
		var count = 0;

		for(var media : items) {
			if(count++ >= 24) break;
			if(media == null || media.getTitle() == null) continue;
			start(context, media, null, WARMUP);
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
		start(context.getApplicationContext(), media, callback, POOL);
	}

	private static void start(@NonNull Context app, @NonNull CatalogMedia media, @Nullable Consumer<Extras> callback, @NonNull ExecutorService pool) {
		var key = media.getTitle();
		if(key == null) return;

		loadDisk(app);
		var cached = CACHE.get(key);

		if(cached != null) {
			if(callback != null) callback.accept(cached);
			return;
		}

		Job job;
		var created = false;

		while(true) {
			job = WAITING.get(key);

			if(job == null) {
				var fresh = new Job();
				if(WAITING.putIfAbsent(key, fresh) != null) continue;
				job = fresh;
				created = true;
			}

			synchronized(job) {
				if(job.done) {
					// It finished a moment ago
					var answer = CACHE.get(key);
					if(answer != null) {
						if(callback != null) callback.accept(answer);
						return;
					}

					WAITING.remove(key, job);
					continue;
				}

				if(callback != null) job.callbacks.add(callback);
			}

			break;
		}

		// A card on screen must not wait behind the background warm up: it queues the same job on its own threads
		if(!created && pool == WARMUP) return;

		var work = job;
		var task = (Runnable) () -> run(app, media, key, work);
		pool.execute(task);
	}

	private static void run(@NonNull Context app, @NonNull CatalogMedia media, @NonNull String key, @NonNull Job job) {
		if(!job.claimed.compareAndSet(false, true)) return;

		String logo = null, rating = null, audio = null;

		var titles = new java.util.ArrayList<String>();
		if(media.getTitle() != null) titles.add(media.getTitle());
		for(var title : media.titles) if(title != null && !titles.contains(title)) titles.add(title);

		// A failed request is not remembered, so one more try before giving up on the artwork
		for(int attempt = 0; attempt < 3 && logo == null; attempt++) {
			try { logo = TitleLogo.find(app, titles); } catch(Exception ignored) {}
			if(logo == null && attempt < 2) try { Thread.sleep(700L * (attempt + 1)); } catch(InterruptedException ignored) {}
		}

		try { rating = TitleLogo.rating(app, titles); } catch(Exception ignored) {}
		// The MAL-Dubs list covers every server; without data the anime is subtitled only
		try { audio = DubList.label(app, media); } catch(Exception ignored) {}
		if(audio == null) audio = "Subtitled";

		if(rating == null) rating = estimate(media);

		var result = new Extras(logo, rating, audio);

		if(logo != null) {
			CACHE.put(key, result);
			saveDisk(app, key, result);

			// The picture is downloaded now too, so it is drawn without waiting once the card shows
			var url = logo;
			MAIN.post(() -> {
				try { com.bumptech.glide.Glide.with(app).load(url).override(400, 160).preload(400, 160); } catch(Throwable ignored) {}
			});
		}

		java.util.List<Consumer<Extras>> callbacks;

		synchronized(job) {
			job.done = true;
			callbacks = new java.util.ArrayList<>(job.callbacks);
			WAITING.remove(key, job);
		}

		MAIN.post(() -> { for(var c : callbacks) c.accept(result); });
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
