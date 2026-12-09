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

	private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
	private static final Map<String, Extras> CACHE = new ConcurrentHashMap<>();
	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private MediaExtras() {}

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

		var cached = CACHE.get(key);

		if(cached != null) {
			callback.accept(cached);
			return;
		}

		POOL.execute(() -> {
			String logo = null, rating = null, audio = null;

			var titles = new java.util.ArrayList<String>();
			if(media.getTitle() != null) titles.add(media.getTitle());
			for(var title : media.titles) if(title != null && !titles.contains(title)) titles.add(title);

			// A failed request is not remembered, so one more try before giving up on the artwork
			for(int attempt = 0; attempt < 3 && logo == null; attempt++) {
				try { logo = TitleLogo.find(app, titles); } catch(Exception ignored) {}
				if(logo == null && attempt < 2) try { Thread.sleep(1200L * (attempt + 1)); } catch(InterruptedException ignored) {}
			}

			try { rating = TitleLogo.rating(app, titles); } catch(Exception ignored) {}
			// The MAL-Dubs list covers every server; without data the anime is subtitled only
			try { audio = DubList.label(app, media); } catch(Exception ignored) {}
			if(audio == null) audio = "Subtitled";

			if(rating == null) rating = estimate(media);

			var result = new Extras(logo, rating, audio);
			if(logo != null) CACHE.put(key, result);
			MAIN.post(() -> callback.accept(result));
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
