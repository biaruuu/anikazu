package com.mrboomdev.awery.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;

import androidx.annotation.StyleRes;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.DynamicColorsOptions;
import com.mrboomdev.awery.R;
import com.mrboomdev.awery.data.settings.AwerySettings;

public class ThemeManager {
	private static final Theme DEFAULT_THEME = Theme.BLUE;
	private static final String DEFAULTS_VERSION_KEY = "settings_theme_defaults_version";
	private static final int DEFAULTS_VERSION = 3;

	/**
	 * The app is always dark, with a blue accent or, for the ones that prefer it, a pink one.
	 * Older versions saved other palettes, light mode and Material You, those are reset once.
	 */
	public static void applyDefaultsOnce(Context context) {
		try {
			applyDefaultsOnceImpl(context);
		} catch(Throwable t) {
			android.util.Log.e("ThemeManager", "Failed to apply the default theme settings", t);
		}
	}

	private static void applyDefaultsOnceImpl(Context context) {
		var prefs = AwerySettings.getInstance(context);

		if(prefs.contains(DEFAULTS_VERSION_KEY) && prefs.getInt(DEFAULTS_VERSION_KEY, 0) >= DEFAULTS_VERSION) {
			return;
		}

		prefs.setBoolean(AwerySettings.theme.DARK_THEME, true);
		prefs.setBoolean(AwerySettings.theme.USE_MATERIAL_YOU, false);
		prefs.setBoolean(AwerySettings.theme.USE_OLED, false);

		// Read the stored value directly: the settings map can not be parsed this early on startup
		var saved = prefs.getString(AwerySettings.theme.THEME_PALLET, null);
		if(!"PINK".equals(saved)) prefs.setString(AwerySettings.theme.THEME_PALLET, DEFAULT_THEME.name());

		prefs.setInt(DEFAULTS_VERSION_KEY, DEFAULTS_VERSION);
		prefs.saveSync();
	}

	public static boolean isMaterialYou(Context context) {
		return false;
	}

	public static boolean isAmoled(Context context) {
		return false;
	}

	public static void apply(Activity activity, Bitmap bitmap) {
		try {
			applyImpl(activity);
		} catch(Throwable t) {
			android.util.Log.e("ThemeManager", "Failed to apply the theme", t);
			activity.setTheme(DEFAULT_THEME.getRes());
		}
	}

	private static void applyImpl(Activity activity) {
		var prefs = AwerySettings.getInstance(activity);
		Theme theme = DEFAULT_THEME;

		try {
			theme = Theme.valueOf(prefs.getString(AwerySettings.theme.THEME_PALLET, DEFAULT_THEME.name()));
		} catch(Exception e) {
			prefs.setString(AwerySettings.theme.THEME_PALLET, theme.name());
		}

		activity.setTheme(theme.getRes());
	}

	public static void apply(Activity activity) {
		apply(activity, null);
	}

	public enum Theme {
		BLUE(R.style.Theme_Awery_CrBlue),
		PINK(R.style.Theme_Awery_CrPink);

		private final int res;

		Theme(int res) {
			this.res = res;
		}

		@StyleRes
		public int getOledRes() {
			return res;
		}

		@StyleRes
		public int getRes() {
			return res;
		}
	}

	/** The accent color of the palette the user picked, for views that do not follow the activity theme. */
	public static int accentColor(Context context) {
		try {
			var saved = AwerySettings.getInstance(context).getString(AwerySettings.theme.THEME_PALLET, DEFAULT_THEME.name());
			var pink = "PINK".equals(saved);
			return androidx.core.content.ContextCompat.getColor(context, pink
					? com.mrboomdev.awery.R.color.cr_pink_color_primary
					: com.mrboomdev.awery.R.color.cr_blue_color_primary);
		} catch(Throwable t) {
			return 0xFF3D8BFF;
		}
	}
}
