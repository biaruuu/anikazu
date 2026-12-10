package com.biaruuu.anikazu.ui.activity.player;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.ui.ThemeManager;

import java.util.List;

/** The video quality menu: Highest Available, Moderate, Data Saver, and an Advanced list with every resolution. */
final class QualityPanel {
	private final PlayerActivity activity;
	private final float dp;
	private final int accent;
	private Dialog dialog;
	private LinearLayout body;
	private TextView title;
	private ImageView back;
	private final int textColor, subtleColor;

	QualityPanel(PlayerActivity activity) {
		this.activity = activity;
		this.dp = activity.getResources().getDisplayMetrics().density;
		this.accent = ThemeManager.accentColor(activity);
		// Colours come from the app theme, so the blue and the pink theme both look right
		this.textColor = com.google.android.material.color.MaterialColors.getColor(activity, com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
		this.subtleColor = com.google.android.material.color.MaterialColors.getColor(activity, com.google.android.material.R.attr.colorOnSurfaceVariant, subtleColor);
	}

	private int px(int value) {
		return (int) (value * dp);
	}

	void show() {
		var sheet = new com.google.android.material.bottomsheet.BottomSheetDialog(activity);
		dialog = sheet;

		var panel = new LinearLayout(activity);
		panel.setOrientation(LinearLayout.VERTICAL);

		var header = new LinearLayout(activity);
		header.setGravity(Gravity.CENTER_VERTICAL);
		header.setPadding(px(12), px(8), px(12), px(8));

		back = new ImageView(activity);
		back.setImageResource(R.drawable.ic_back);
		back.setColorFilter(textColor);
		back.setPadding(px(10), px(10), px(10), px(10));
		header.addView(back, new LinearLayout.LayoutParams(px(44), px(44)));

		title = new TextView(activity);
		title.setTextColor(textColor);
		title.setTextSize(20);
		title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
		title.setPadding(px(8), 0, 0, 0);
		header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

		var close = new TextView(activity);
		close.setText("\u2715");
		close.setTextColor(textColor);
		close.setTextSize(20);
		close.setGravity(Gravity.CENTER);
		close.setOnClickListener(v -> dialog.dismiss());
		header.addView(close, new LinearLayout.LayoutParams(px(44), px(44)));
		panel.addView(header);

		var line = new View(activity);
		line.setBackgroundColor(subtleColor & 0x55FFFFFF | 0x33000000);
		panel.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, px(1))));

		body = new LinearLayout(activity);
		body.setOrientation(LinearLayout.VERTICAL);

		// Scrolls inside the sheet; in landscape the sheet opens fully so every resolution can be reached
		var scroll = new androidx.core.widget.NestedScrollView(activity);
		scroll.setNestedScrollingEnabled(true);
		scroll.addView(body);
		panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

		showMain();

		sheet.setContentView(panel);
		sheet.getBehavior().setSkipCollapsed(true);
		sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
		sheet.show();
	}

	private void showMain() {
		title.setText("Quality");
		back.setVisibility(View.INVISIBLE);
		back.setOnClickListener(null);
		body.removeAllViews();

		var mode = activity.getQualityMode();

		row("Highest Available", null, mode.equals("highest"), () -> choose("highest"));
		row("Moderate", null, mode.equals("moderate"), () -> choose("moderate"));
		row("Data Saver", null, mode.equals("saver"), () -> choose("saver"));
		arrow("Advanced", this::showAdvanced);
	}

	private void showAdvanced() {
		title.setText("Advanced Quality");
		back.setVisibility(View.VISIBLE);
		back.setOnClickListener(v -> showMain());
		body.removeAllViews();

		var mode = activity.getQualityMode();
		row("Auto", "Automatically adjusts to your connection.", mode.equals("auto"), () -> choose("auto"));

		List<Integer> heights = activity.getAvailableHeights();

		for(var height : heights) {
			row(height + "p", null, mode.equals("h:" + height), () -> choose("h:" + height));
		}
	}

	private void rowRipple(View row) {
		var value = new android.util.TypedValue();
		if(activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true)) row.setBackgroundResource(value.resourceId);
	}

	private void choose(String mode) {
		activity.setQualityMode(mode);
		dialog.dismiss();
	}

	private void row(String label, String subtitle, boolean selected, Runnable click) {
		var row = new LinearLayout(activity);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(px(24), px(subtitle == null ? 16 : 12), px(24), px(subtitle == null ? 16 : 12));
		rowRipple(row);

		var texts = new LinearLayout(activity);
		texts.setOrientation(LinearLayout.VERTICAL);

		var name = new TextView(activity);
		name.setText(label);
		name.setTextColor(textColor);
		name.setTextSize(19);
		texts.addView(name);

		if(subtitle != null) {
			var sub = new TextView(activity);
			sub.setText(subtitle);
			sub.setTextColor(subtleColor);
			sub.setTextSize(15);
			sub.setPadding(0, px(6), 0, 0);
			texts.addView(sub);
		}

		row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

		if(selected) {
			var check = new TextView(activity);
			check.setText("✓");
			check.setTextColor(accent);
			check.setTextSize(24);
			row.addView(check);
		}

		row.setOnClickListener(v -> click.run());
		body.addView(row);
	}

	private void arrow(String label, Runnable click) {
		var row = new LinearLayout(activity);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(px(24), px(16), px(24), px(16));
		rowRipple(row);

		var name = new TextView(activity);
		name.setText(label);
		name.setTextColor(textColor);
		name.setTextSize(19);
		row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

		var chevron = new TextView(activity);
		chevron.setText("›");
		chevron.setTextColor(accent);
		chevron.setTextSize(28);
		row.addView(chevron);

		row.setOnClickListener(v -> click.run());
		body.addView(row);
	}
}
