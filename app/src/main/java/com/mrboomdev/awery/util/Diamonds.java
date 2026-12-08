package com.mrboomdev.awery.util;

import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;

import androidx.annotation.NonNull;

/** Crunchyroll separates its details with a small diamond instead of a dot. */
public final class Diamonds {
	private Diamonds() {}

	private static final class Small extends MetricAffectingSpan {
		@Override
		public void updateDrawState(TextPaint paint) { shrink(paint); }

		@Override
		public void updateMeasureState(@NonNull TextPaint paint) { shrink(paint); }

		private static void shrink(@NonNull TextPaint paint) {
			var size = paint.getTextSize();
			paint.setTextSize(size * .45f);
			paint.baselineShift -= (int) (size * .22f);
		}
	}

	@NonNull
	public static CharSequence format(@NonNull String text) {
		var builder = new SpannableStringBuilder(text.replace('\u2022', '\u25C6'));

		for(int i = 0; i < builder.length(); i++) {
			if(builder.charAt(i) == '\u25C6') builder.setSpan(new Small(), i, i + 1, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
		}

		return builder;
	}
}
