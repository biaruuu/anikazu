package com.biaruuu.anikazu.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Fonts for the captions: the ones every Android phone has, and open licence fonts that ship inside the app. */
public final class CaptionFonts {
	/** @param asset file in assets/fonts, or null for a system family named by {@code family} */
	public record Font(String key, String label, @Nullable String asset, @Nullable String family) {}

	public static final Font[] ALL = {
			new Font("default", "Default", null, null),
			new Font("roboto", "Roboto", null, "sans-serif"),
			new Font("roboto_condensed", "Roboto Condensed", null, "sans-serif-condensed"),
			new Font("noto_serif", "Noto Serif", null, "serif"),
			new Font("trebuchet", "Trebuchet MS", "trebuchet.ttf", null),
			new Font("inter", "Inter", "inter.ttf", null),
			new Font("poppins", "Poppins", "poppins.ttf", null),
			new Font("fira_sans", "Fira Sans", "firasans.ttf", null),
			new Font("montserrat", "Montserrat", "montserrat.ttf", null),
			new Font("open_sans", "Open Sans", "opensans.ttf", null),
			new Font("lato", "Lato", "lato.ttf", null),
			new Font("nunito", "Nunito", "nunito.ttf", null),
			new Font("source_sans", "Source Sans 3", "sourcesans3.ttf", null),
			new Font("rubik", "Rubik", "rubik.ttf", null),
			new Font("work_sans", "Work Sans", "worksans.ttf", null),
			new Font("atkinson", "Atkinson Hyperlegible", "atkinsonhyperlegible.ttf", null),
			new Font("comic_neue", "Comic Neue", "comicneue.ttf", null),
			new Font("lora", "Lora (serif)", "lora.ttf", null),
			new Font("roboto_mono", "Roboto Mono", "robotomono.ttf", null),
			new Font("jetbrains_mono", "JetBrains Mono", "jetbrainsmono.ttf", null),
			new Font("casual", "Casual", null, "casual"),
			new Font("cursive", "Cursive", null, "cursive"),
	};

	private static final Map<String, Typeface> CACHE = new HashMap<>();

	private CaptionFonts() {}

	@NonNull
	public static Font find(@Nullable String key) {
		for(var font : ALL) if(font.key().equals(key)) return font;
		return ALL[0];
	}

	/** Null for "Default": the caption style decides. */
	@Nullable
	public static synchronized Typeface typeface(@NonNull Context context, @Nullable String key) {
		var font = find(key);
		if(font.asset() == null && font.family() == null) return null;

		var cached = CACHE.get(font.key());
		if(cached != null) return cached;

		Typeface result = null;

		try {
			if(font.asset() != null) {
				var path = "fonts/" + font.asset();

				if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					// Variable fonts are pinned to the regular weight, some of them start at a thin one
					result = new Typeface.Builder(context.getAssets(), path)
							.setFontVariationSettings("'wght' 400")
							.setWeight(400)
							.build();
				}

				if(result == null) result = Typeface.createFromAsset(context.getAssets(), path);
			} else {
				result = Typeface.create(font.family(), Typeface.NORMAL);
			}
		} catch(Throwable ignored) {}

		if(result != null) CACHE.put(font.key(), result);
		return result;
	}
}
