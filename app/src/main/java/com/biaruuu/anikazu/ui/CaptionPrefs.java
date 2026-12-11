package com.biaruuu.anikazu.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.accessibility.CaptioningManager;

import androidx.annotation.NonNull;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;

/**
 * The caption look chosen by the user. By default the phone's own caption settings are followed; when the phone has
 * captions switched off in its settings, the standard look is used: medium size, white text on a black box.
 */
public final class CaptionPrefs {
	public static final String[] SIZE_KEYS = { "system", "very_small", "small", "medium", "large", "very_large" };
	public static final String[] SIZE_LABELS = { "Follow system", "Very small", "Small", "Medium", "Large", "Very large" };
	public static final String[] STYLE_KEYS = { "system", "white_on_black", "black_on_white", "yellow_on_black", "yellow_on_blue" };
	public static final String[] STYLE_LABELS = { "Follow system", "White on black", "Black on white", "Yellow on black", "Yellow on blue" };

	private CaptionPrefs() {}

	private static SharedPreferences prefs(Context context) {
		return context.getSharedPreferences("caption_style", Context.MODE_PRIVATE);
	}

	public static String size(Context context) { return prefs(context).getString("size", "system"); }
	public static String style(Context context) { return prefs(context).getString("style", "system"); }
	public static boolean noBox(Context context) { return prefs(context).getBoolean("no_box", false); }

	/** How solid the dark box behind the captions is, 0 to 100. -1 means the style's own box is left as it is. */
	public static int boxOpacity(Context context) { return prefs(context).getInt("box_opacity", -1); }
	public static void setBoxOpacity(Context context, int percent) { prefs(context).edit().putInt("box_opacity", Math.max(0, Math.min(100, percent))).apply(); }

	/** What the slider shows: the chosen value, or the box the current style has. */
	public static int boxOpacityPercent(Context context) {
		var chosen = boxOpacity(context);
		if(chosen >= 0) return chosen;
		return Math.round(Color.alpha(build(context, style(context), false, false).backgroundColor) * 100f / 255f);
	}

	public static String font(Context context) { return prefs(context).getString("font", "default"); }
	public static void setFont(Context context, String value) { prefs(context).edit().putString("font", value).apply(); }

	/** How many milliseconds the caption times are moved. Negative shows captions earlier. */
	public static int offsetMs(Context context) { return prefs(context).getInt("offset_ms", 0); }
	public static void setOffsetMs(Context context, int value) { prefs(context).edit().putInt("offset_ms", value).apply(); }

	public static void setSize(Context context, String value) { prefs(context).edit().putString("size", value).apply(); }
	public static void setStyle(Context context, String value) { prefs(context).edit().putString("style", value).apply(); }
	public static void setNoBox(Context context, boolean value) { prefs(context).edit().putBoolean("no_box", value).apply(); }

	public static String label(String[] keys, String[] labels, String key) {
		for(int i = 0; i < keys.length; i++) if(keys[i].equals(key)) return labels[i];
		return labels[0];
	}

	private static boolean systemOn(Context context) {
		var manager = (CaptioningManager) context.getSystemService(Context.CAPTIONING_SERVICE);
		return manager != null && manager.isEnabled();
	}

	private static float fraction(String size) {
		return switch(size) {
			case "very_small" -> 0.038f;
			case "small" -> 0.045f;
			case "large" -> 0.062f;
			case "very_large" -> 0.074f;
			default -> 0.052f;
		};
	}

	/** The look of one preset, or the phone's own when "system" is chosen and the phone has captions on. */
	@NonNull
	public static CaptionStyleCompat styleFor(Context context, String key, boolean noBox) {
		return build(context, key, noBox, true);
	}

	@NonNull
	private static CaptionStyleCompat build(Context context, String key, boolean noBox, boolean withOpacity) {
		var regular = Typeface.create("sans-serif", Typeface.NORMAL);
		CaptionStyleCompat style;

		if(key.equals("system") && systemOn(context)) {
			var manager = (CaptioningManager) context.getSystemService(Context.CAPTIONING_SERVICE);
			style = CaptionStyleCompat.createFromCaptionStyle(manager.getUserStyle());
		} else {
			style = switch(key) {
				case "black_on_white" -> new CaptionStyleCompat(Color.BLACK, Color.WHITE, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, regular);
				case "yellow_on_black" -> new CaptionStyleCompat(Color.YELLOW, 0xE6000000, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, regular);
				case "yellow_on_blue" -> new CaptionStyleCompat(Color.YELLOW, 0xFF0000FF, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, regular);
				default -> new CaptionStyleCompat(Color.WHITE, 0xE6000000, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, regular);
			};
		}

		var font = CaptionFonts.typeface(context, font(context));

		if(font != null) {
			style = new CaptionStyleCompat(style.foregroundColor, style.backgroundColor, style.windowColor,
					style.edgeType, style.edgeColor, font);
		}

		if(noBox) {
			var fg = style.foregroundColor;
			var dark = (0.2126f * Color.red(fg) + 0.7152f * Color.green(fg) + 0.0722f * Color.blue(fg)) / 255f < 0.5f;

			style = new CaptionStyleCompat(style.foregroundColor, Color.TRANSPARENT, Color.TRANSPARENT,
					CaptionStyleCompat.EDGE_TYPE_OUTLINE, dark ? Color.WHITE : Color.BLACK,
					style.typeface != null ? style.typeface : regular);
		}

		var opacity = boxOpacity(context);

		if(withOpacity && !noBox && opacity >= 0) {
			style = new CaptionStyleCompat(style.foregroundColor,
					(style.backgroundColor & 0x00FFFFFF) | (Math.round(opacity * 2.55f) << 24),
					style.windowColor, style.edgeType, style.edgeColor, style.typeface);
		}

		return style;
	}

	/**
	 * @param sizeScale 1 in the player. The preview is smaller than the screen, so it passes how many times bigger
	 *                  the player is, and the text then has the same real size.
	 */
	public static void apply(@NonNull Context context, @NonNull SubtitleView view, float sizeScale) {
		// What the subtitle file asks for (size, colours, position) is ignored: every server looks the same
		view.setApplyEmbeddedStyles(false);
		view.setApplyEmbeddedFontSizes(false);
		view.setBottomPaddingFraction(0.045f);

		var size = size(context);

		if(size.equals("system") && systemOn(context)) {
			view.setUserDefaultTextSize();
			// The phone's own scale is relative to the view height, same correction as below
			if(sizeScale != 1f) {
				var manager = (CaptioningManager) context.getSystemService(Context.CAPTIONING_SERVICE);
				view.setFractionalTextSize(0.0533f * manager.getFontScale() * sizeScale);
			}
		} else {
			view.setFractionalTextSize(fraction(size.equals("system") ? "medium" : size) * sizeScale);
		}

		view.setStyle(styleFor(context, style(context), noBox(context)));
	}
}
