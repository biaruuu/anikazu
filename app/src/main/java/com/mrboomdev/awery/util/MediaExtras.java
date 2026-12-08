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

	/** When each entry was found. Old entries are still shown at once, but looked up again in the background. */
	private static final Map<String, Long> FOUND_AT = new ConcurrentHashMap<>();
	private static final Map<String, Extras> MISSES = new ConcurrentHashMap<>();
	private static final Map<String, Long> MISSED_AT = new ConcurrentHashMap<>();
	private static final long REFRESH_AFTER = 12L * 3_600_000;
	private static final long RETRY_MISS_AFTER = 3L * 60_000;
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
				FOUND_AT.putIfAbsent(key, array.optLong(3, 0));
			}
		} catch(Throwable ignored) {}
	}

	private static synchronized void persist(Context context) {
		try {
			var json = new org.json.JSONObject();

			for(var entry : CACHE.entrySet()) {
				var value = entry.getValue();
				json.put(entry.getKey(), new org.json.JSONArray().put(value.logo()).put(value.rating()).put(value.audio()).put(FOUND_AT.getOrDefault(entry.getKey(), 0L)));
			}

			java.nio.file.Files.write(storeFile(context).toPath(), json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
		} catch(Throwable ignored) {}
	}

	/** Starts looking up the artwork of every card of a list at once, so nothing waits for the user to scroll. */
	public static void prefetch(@Nullable Iterable<? extends CatalogMedia> items) {
		if(items == null) return;

		var context = com.mrboomdev.awery.app.AweryLifecycle.getAnyContext();
		if(context == null) return;

		var list = new java.util.ArrayList<CatalogMedia>();
		for(var item : items) if(item != null) list.add(item);

		// One request finds the MyAnimeList id of every card, then each card looks up its artwork on its own
		POOL.execute(() -> {
			try {
				var ids = new java.util.ArrayList<String>();
				for(var item : list) {
					var id = item.getId("anilist");
					if(id != null && item.getId("mal") == null) ids.add(id);
				}
				DubList.prefetchMal(context.getApplicationContext(), ids);
			} catch(Throwable ignored) {}

			MAIN.post(() -> { for(var item : list) load(context, item, extras -> {}); });
		});
	}

	/** Something to show at once: the cached data, or a guess from the genres. */
	@NonNull
	public static Extras quick(@NonNull CatalogMedia media) {
		var known = cached(media);
		return known != null ? known : new Extras(null, estimate(media), "Subtitled");
	}

	@Nullable
	public static Extras cached(@NonNull CatalogMedia media) {
		var key = keyOf(media);
		return key == null ? null : CACHE.get(key);
	}

	/** The callback runs on the main thread and is always called, with the best data there is. */
	public static void load(@NonNull Context context, @NonNull CatalogMedia media, @NonNull Consumer<Extras> callback) {
		var app = context.getApplicationContext();
		var key = keyOf(media);

		if(key == null) {
			callback.accept(quick(media));
			return;
		}

		restore(app);
		var cached = CACHE.get(key);
		var age = System.currentTimeMillis() - FOUND_AT.getOrDefault(key, 0L);

		// Data that is still fresh. Older data is shown at once and looked up again in the background (real time).
		if(cached != null && age < REFRESH_AFTER) {
			callback.accept(cached);
			return;
		}

		var missed = MISSES.get(key);

		if(cached == null && missed != null && System.currentTimeMillis() - MISSED_AT.getOrDefault(key, 0L) < RETRY_MISS_AFTER) {
			callback.accept(missed);
			return;
		}

		if(cached != null) callback.accept(cached);

		// Everyone asking for the same title shares one lookup
		synchronized(WAITING) {
			var waiting = WAITING.get(key);

			if(waiting != null) {
				if(cached == null) waiting.add(callback);
				return;
			}

			var list = new java.util.ArrayList<Consumer<Extras>>();
			if(cached == null) list.add(callback);
			WAITING.put(key, list);
		}

		POOL.execute(() -> {
			Extras result;
			var complete = false;

			try {
				var titles = new java.util.ArrayList<String>();
				if(media.getTitle() != null) titles.add(media.getTitle());
				for(var title : media.titles) if(title != null && !titles.contains(title)) titles.add(title);

				String logo = null, rating = null;

				// A failed request is not remembered, so one more try before giving up on the artwork
				for(int attempt = 0; attempt < 2 && logo == null; attempt++) {
					try { logo = TitleLogo.find(app, titles); } catch(Throwable ignored) {}
					if(logo == null && attempt < 1) try { Thread.sleep(800L); } catch(InterruptedException ignored) {}
				}

				try { rating = TitleLogo.rating(app, titles); } catch(Throwable ignored) {}

				// The MAL-Dubs list covers every server. "" means the anime is known and has no dub, null means the data
				// could not be loaded just now: it shows as subtitled but is looked up again later instead of being kept
				String audio = null;
				try { audio = DubList.resolve(app, media); } catch(Throwable ignored) {}
				complete = audio != null;
				if(audio == null || audio.isEmpty()) audio = "Subtitled";

				if(rating == null) rating = estimate(media);

				result = new Extras(logo, rating, audio);

				if(complete && (logo != null || cached != null && cached.logo() == null)) {
					CACHE.put(key, result);
					FOUND_AT.put(key, System.currentTimeMillis());
					MISSES.remove(key);
					persist(app);
				} else if(cached != null && logo == null) {
					// A refresh that found nothing must not wipe the artwork that was there
					result = new Extras(cached.logo(), rating, audio);
					if(complete) {
						CACHE.put(key, result);
						FOUND_AT.put(key, System.currentTimeMillis());
					}
				} else {
					MISSES.put(key, result);
					MISSED_AT.put(key, System.currentTimeMillis());
				}

				if(result.logo() != null) {
					var url = result.logo();

					// Download the artwork now, so it is already there when the card shows it
					MAIN.post(() -> {
						try { com.bumptech.glide.Glide.with(app).load(url).override(400, 160).preload(400, 160); } catch(Throwable ignored) {}
					});
				}
			} catch(Throwable t) {
				result = quick(media);
			}

			java.util.List<Consumer<Extras>> callbacks;
			synchronized(WAITING) { callbacks = WAITING.remove(key); }
			var done = callbacks;
			var finalResult = result;

			MAIN.post(() -> {
				if(done != null) for(var waiter : done) {
					try { waiter.accept(finalResult); } catch(Throwable ignored) {}
				}
			});
		});
	}

	@Nullable
	private static String keyOf(@NonNull CatalogMedia media) {
		var title = media.getTitle();
		if(title != null) return title;

		var id = media.getId("anilist");
		return id == null ? null : "anilist:" + id;
	}

	/**
	 * Shows the title artwork on a card. When the picture can't be downloaded the title is set as bold text instead,
	 * so a card never ends up with an empty space.
	 */
	public static void bindLogo(@NonNull android.widget.ImageView logo, @NonNull android.widget.TextView fallback,
	                            @Nullable String title, @Nullable String url) {
		if(url == null) {
			logo.setVisibility(android.view.View.GONE);
			fallback.setText(title);
			fallback.setVisibility(android.view.View.VISIBLE);
			return;
		}

		fallback.setVisibility(android.view.View.GONE);
		logo.setVisibility(android.view.View.VISIBLE);

		try {
			com.bumptech.glide.Glide.with(logo).load(url).override(400, 160)
					.listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
						@Override
						public boolean onLoadFailed(@Nullable com.bumptech.glide.load.engine.GlideException e, Object model,
						                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, boolean first) {
							MAIN.post(() -> {
								logo.setVisibility(android.view.View.GONE);
								fallback.setText(title);
								fallback.setVisibility(android.view.View.VISIBLE);
							});
							return false;
						}

						@Override
						public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model,
						                               com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
						                               com.bumptech.glide.load.DataSource source, boolean first) {
							return false;
						}
					})
					.into(logo);
		} catch(IllegalArgumentException e) {
			logo.setVisibility(android.view.View.GONE);
			fallback.setText(title);
			fallback.setVisibility(android.view.View.VISIBLE);
		}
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
