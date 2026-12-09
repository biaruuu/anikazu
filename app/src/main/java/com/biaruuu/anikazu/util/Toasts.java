package com.biaruuu.anikazu.util;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.app.AweryLifecycle;

/**
 * Short messages in a white card with an icon, like the "Added to Watchlist" one of a streaming service.
 * Works from any thread. Falls back to a normal toast when there is no screen to put it on.
 */
public final class Toasts {
	private Toasts() {}

	public static void success(Context context, String text) {
		show(context, text, R.drawable.ic_toast_check);
	}

	public static void info(Context context, String text) {
		show(context, text, R.drawable.ic_toast_info);
	}

	public static void error(Context context, String text) {
		show(context, text, R.drawable.ic_toast_error);
	}

	public static void show(@Nullable Context context, String text, @DrawableRes int icon) {
		AweryLifecycle.runOnUiThread(() -> {
			Activity activity = context != null ? AweryLifecycle.getActivity(context) : null;
			if(activity == null) activity = AweryLifecycle.getAnyActivity(Activity.class);

			View root = activity != null ? activity.findViewById(android.R.id.content) : null;

			if(root == null) {
				android.widget.Toast.makeText(context != null ? context : AweryLifecycle.getAnyContext(), text, android.widget.Toast.LENGTH_SHORT).show();
				return;
			}

			var snackbar = Snackbar.make(root, "", 2600);
			var view = (Snackbar.SnackbarLayout) snackbar.getView();
			var density = root.getResources().getDisplayMetrics().density;

			var background = new GradientDrawable();
			background.setColor(0xFFFFFFFF);
			background.setCornerRadius(6 * density);
			view.setBackgroundTintList(null);
			view.setBackground(background);
			view.setAlpha(1f);
			view.setPadding(0, 0, 0, 0);

			var message = (TextView) view.findViewById(com.google.android.material.R.id.snackbar_text);
			message.setText(text);
			message.setTextColor(0xFF1B1B1B);
			message.setTextSize(15);
			message.setMaxLines(3);
			message.setGravity(Gravity.CENTER_VERTICAL);
			message.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
			message.setCompoundDrawablePadding((int) (14 * density));
			message.setPadding((int) (16 * density), (int) (18 * density), (int) (16 * density), (int) (18 * density));

			var params = view.getLayoutParams();

			if(params instanceof ViewGroup.MarginLayoutParams margins) {
				margins.setMargins((int) (16 * density), 0, (int) (16 * density), (int) (24 * density));
				view.setLayoutParams(margins);
			}

			snackbar.show();
		});
	}
}
