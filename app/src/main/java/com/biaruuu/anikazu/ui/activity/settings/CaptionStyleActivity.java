package com.biaruuu.anikazu.ui.activity.settings;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.text.Cue;
import androidx.media3.ui.SubtitleView;

import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.ui.CaptionFonts;
import com.biaruuu.anikazu.ui.CaptionPrefs;
import com.biaruuu.anikazu.ui.ThemeManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;

/** Text size and caption style, with a preview, like the phone's own caption settings. */
public class CaptionStyleActivity extends AppCompatActivity {
	private SubtitleView preview;
	private TextView sizeValue, styleValue, fontValue, timingValue;
	private LinearLayout opacityRow;
	private TextView opacityValue;
	private com.google.android.material.slider.Slider opacitySlider;
	private float dp;
	private int previewHeight;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		dp = getResources().getDisplayMetrics().density;

		var root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundColor(Color.BLACK);
		root.setFitsSystemWindows(true);

		// Title bar
		var bar = new LinearLayout(this);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setPadding(px(8), px(8), px(16), px(8));

		var back = new ImageView(this);
		back.setImageResource(R.drawable.ic_back);
		back.setColorFilter(Color.WHITE);
		back.setPadding(px(12), px(12), px(12), px(12));
		back.setOnClickListener(v -> finish());
		bar.addView(back, new LinearLayout.LayoutParams(px(48), px(48)));

		var title = new TextView(this);
		title.setText("Caption size and style");
		title.setTextColor(Color.WHITE);
		title.setTextSize(20);
		title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
		bar.addView(title);
		root.addView(bar);

		// Preview
		previewHeight = Math.min(px(220), (int) (getResources().getDisplayMetrics().heightPixels * 0.3f));
		var frame = new FrameLayout(this);
		var sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ 0xFF8FA6C6, 0xFFC7BFCB, 0xFF59627A, 0xFF1A1D26 });
		frame.setBackground(sky);
		frame.setOutlineProvider(new ViewOutlineProvider() {
			@Override
			public void getOutline(View view, android.graphics.Outline outline) {
				outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 28 * dp);
			}
		});
		frame.setClipToOutline(true);

		preview = new SubtitleView(this);
		preview.setCues(List.of(new Cue.Builder().setText("Captions will look like this").build()));
		frame.addView(preview, new FrameLayout.LayoutParams(-1, -1));

		var frameParams = new LinearLayout.LayoutParams(-1, previewHeight);
		frameParams.setMargins(px(16), px(8), px(16), px(16));
		root.addView(frame, frameParams);

		// Rows: they scroll, the title and the preview stay on screen so every change can be seen right away
		var content = new LinearLayout(this);
		content.setOrientation(LinearLayout.VERTICAL);

		var scroll = new android.widget.ScrollView(this);
		scroll.setFillViewport(false);
		scroll.setClipToPadding(false);
		scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
		root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

		sizeValue = row(content, "Text size", v -> chooseSize());
		styleValue = row(content, "Caption style", v -> chooseStyle());
		fontValue = row(content, "Font", v -> chooseFont());
		timingValue = row(content, "Caption timing", v -> chooseTiming());

		var boxRow = new LinearLayout(this);
		boxRow.setGravity(Gravity.CENTER_VERTICAL);
		boxRow.setPadding(px(16), px(12), px(16), px(12));

		var texts = new LinearLayout(this);
		texts.setOrientation(LinearLayout.VERTICAL);
		var boxTitle = new TextView(this);
		boxTitle.setText("No dark box");
		boxTitle.setTextColor(Color.WHITE);
		boxTitle.setTextSize(18);
		var boxInfo = new TextView(this);
		boxInfo.setText("Remove the box behind the captions and draw an outline around the letters instead.");
		boxInfo.setTextColor(0xFF9AA0AC);
		boxInfo.setTextSize(14);
		texts.addView(boxTitle);
		texts.addView(boxInfo);
		boxRow.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

		var toggle = new MaterialSwitch(this);
		toggle.setChecked(CaptionPrefs.noBox(this));
		toggle.setOnCheckedChangeListener((button, checked) -> {
			CaptionPrefs.setNoBox(this, checked);
			refresh();
		});
		boxRow.addView(toggle);
		boxRow.setOnClickListener(v -> toggle.toggle());
		content.addView(boxRow);

		// Opacity of the dark box, the preview above changes while the slider moves
		opacityRow = new LinearLayout(this);
		opacityRow.setOrientation(LinearLayout.VERTICAL);
		opacityRow.setPadding(px(16), px(4), px(16), px(8));

		var opacityHead = new LinearLayout(this);
		opacityHead.setGravity(Gravity.CENTER_VERTICAL);
		var opacityTitle = new TextView(this);
		opacityTitle.setText("Dark box opacity");
		opacityTitle.setTextColor(Color.WHITE);
		opacityTitle.setTextSize(18);
		opacityHead.addView(opacityTitle, new LinearLayout.LayoutParams(0, -2, 1));
		opacityValue = new TextView(this);
		opacityValue.setTextColor(0xFF9AA0AC);
		opacityValue.setTextSize(16);
		opacityHead.addView(opacityValue);
		opacityRow.addView(opacityHead);

		opacitySlider = new com.google.android.material.slider.Slider(this);
		opacitySlider.setValueFrom(0);
		opacitySlider.setValueTo(100);
		opacitySlider.setStepSize(5);
		opacitySlider.setValue(Math.round(CaptionPrefs.boxOpacityPercent(this) / 5f) * 5f);
		var accentColor = android.content.res.ColorStateList.valueOf(ThemeManager.accentColor(this));
		opacitySlider.setThumbTintList(accentColor);
		opacitySlider.setTrackActiveTintList(accentColor);
		opacitySlider.setTrackInactiveTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
		opacitySlider.addOnChangeListener((slider, value, fromUser) -> {
			if(!fromUser) return;
			CaptionPrefs.setBoxOpacity(this, Math.round(value));
			refresh();
		});
		opacityRow.addView(opacitySlider, new LinearLayout.LayoutParams(-1, -2));
		content.addView(opacityRow);

		var note = new TextView(this);
		note.setText("By default the captions follow your phone's own caption settings. If your phone has them off, white text on a black box is used.");
		note.setTextColor(0xFF9AA0AC);
		note.setTextSize(13);
		note.setPadding(px(16), px(20), px(16), px(16));
		content.addView(note);

		setContentView(root);
		refresh();
	}

	private int px(int value) {
		return (int) (value * dp);
	}

	private TextView row(LinearLayout root, String name, View.OnClickListener click) {
		var column = new LinearLayout(this);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setPadding(px(16), px(14), px(16), px(14));
		column.setOnClickListener(click);
		column.setBackground(new android.graphics.drawable.RippleDrawable(
				android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, new android.graphics.drawable.ColorDrawable(Color.WHITE)));

		var label = new TextView(this);
		label.setText(name);
		label.setTextColor(Color.WHITE);
		label.setTextSize(18);

		var value = new TextView(this);
		value.setTextColor(0xFF9AA0AC);
		value.setTextSize(14);

		column.addView(label);
		column.addView(value);
		root.addView(column);
		return value;
	}

	private void refresh() {
		sizeValue.setText(CaptionPrefs.label(CaptionPrefs.SIZE_KEYS, CaptionPrefs.SIZE_LABELS, CaptionPrefs.size(this)));
		styleValue.setText(CaptionPrefs.label(CaptionPrefs.STYLE_KEYS, CaptionPrefs.STYLE_LABELS, CaptionPrefs.style(this)));
		fontValue.setText(CaptionFonts.find(CaptionPrefs.font(this)).label());
		timingValue.setText(timingLabel(CaptionPrefs.offsetMs(this)));

		if(opacityRow != null) {
			var boxOn = !CaptionPrefs.noBox(this);
			opacityValue.setText(CaptionPrefs.boxOpacityPercent(this) + "%");
			opacitySlider.setEnabled(boxOn);
			opacityRow.setAlpha(boxOn ? 1f : .4f);
		}

		// The player shows captions over the full screen height, the preview is smaller
		var screen = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
		CaptionPrefs.apply(this, preview, screen / (float) previewHeight);
	}

	private void chooseSize() {
		var current = CaptionPrefs.size(this);
		var index = 0;
		for(int i = 0; i < CaptionPrefs.SIZE_KEYS.length; i++) if(CaptionPrefs.SIZE_KEYS[i].equals(current)) index = i;

		new MaterialAlertDialogBuilder(this)
				.setTitle("Text size")
				.setSingleChoiceItems(CaptionPrefs.SIZE_LABELS, index, (dialog, which) -> {
					CaptionPrefs.setSize(this, CaptionPrefs.SIZE_KEYS[which]);
					refresh();
					dialog.dismiss();
				})
				.show();
	}

	private static final int[] OFFSETS = { -2000, -1500, -1000, -500, -250, 0, 250, 500, 1000, 1500, 2000 };

	private static String timingLabel(int ms) {
		if(ms == 0) return "On time (default)";
		return String.format(java.util.Locale.US, "%.2f s %s", Math.abs(ms) / 1000f, ms < 0 ? "earlier" : "later").replace(".00 ", ".0 ").replace("0 s", " s").replace("  ", " ");
	}

	private void chooseTiming() {
		var labels = new String[OFFSETS.length];
		var index = 5;

		for(int i = 0; i < OFFSETS.length; i++) {
			labels[i] = timingLabel(OFFSETS[i]);
			if(OFFSETS[i] == CaptionPrefs.offsetMs(this)) index = i;
		}

		new MaterialAlertDialogBuilder(this)
				.setTitle("Caption timing")
				.setSingleChoiceItems(labels, index, (dialog, which) -> {
					CaptionPrefs.setOffsetMs(this, OFFSETS[which]);
					refresh();
					dialog.dismiss();
				})
				.show();
	}

	private void chooseFont() {
		var sheet = new BottomSheetDialog(this);
		var column = new LinearLayout(this);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setPadding(px(16), px(20), px(16), px(8));

		var heading = new TextView(this);
		heading.setText("Font");
		heading.setTextColor(Color.WHITE);
		heading.setTextSize(20);
		heading.setPadding(px(8), 0, 0, px(8));
		column.addView(heading);

		var list = new LinearLayout(this);
		list.setOrientation(LinearLayout.VERTICAL);
		var accent = ThemeManager.accentColor(this);
		var current = CaptionPrefs.font(this);

		for(var font : CaptionFonts.ALL) {
			var item = new TextView(this);
			item.setText(font.label() + (font.key().equals(current) ? "   \u2713" : ""));
			item.setTextSize(20);
			item.setTextColor(font.key().equals(current) ? accent : Color.WHITE);
			item.setPadding(px(8), px(14), px(8), px(14));

			var typeface = CaptionFonts.typeface(this, font.key());
			if(typeface != null) item.setTypeface(typeface);

			item.setOnClickListener(v -> {
				CaptionPrefs.setFont(this, font.key());
				refresh();
				sheet.dismiss();
			});

			list.addView(item);
		}

		var scroll = new android.widget.ScrollView(this);
		scroll.addView(list);
		column.addView(scroll, new LinearLayout.LayoutParams(-1, px(420)));

		var note = new TextView(this);
		note.setText("Fonts apply to captions in the video player.");
		note.setTextColor(0xFF9AA0AC);
		note.setTextSize(12);
		note.setPadding(px(8), px(8), px(8), px(16));
		column.addView(note);

		sheet.setContentView(column);
		sheet.show();
	}

	private void chooseStyle() {
		var sheet = new BottomSheetDialog(this);
		var column = new LinearLayout(this);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setPadding(px(16), px(20), px(16), px(24));

		var heading = new TextView(this);
		heading.setText("Caption style");
		heading.setTextColor(Color.WHITE);
		heading.setTextSize(20);
		heading.setPadding(px(8), 0, 0, px(12));
		column.addView(heading);

		var grid = new GridLayout(this);
		grid.setColumnCount(2);
		var accent = ThemeManager.accentColor(this);
		var current = CaptionPrefs.style(this);

		for(int i = 0; i < CaptionPrefs.STYLE_KEYS.length; i++) {
			var key = CaptionPrefs.STYLE_KEYS[i];
			var style = CaptionPrefs.styleFor(this, key, false);

			var tile = new LinearLayout(this);
			tile.setOrientation(LinearLayout.VERTICAL);
			tile.setGravity(Gravity.CENTER_HORIZONTAL);
			tile.setPadding(px(6), px(6), px(6), px(6));

			var swatch = new FrameLayout(this);
			var swatchBackground = new GradientDrawable();
			swatchBackground.setColor(0xFF3A3A3A);
			swatchBackground.setCornerRadius(10 * dp);
			if(key.equals(current)) swatchBackground.setStroke(px(2), accent);
			swatch.setBackground(swatchBackground);

			var sample = new TextView(this);
			sample.setText("Aa");
			sample.setTextSize(30);
			sample.setTextColor(style.foregroundColor);
			sample.setBackgroundColor(style.backgroundColor);
			sample.setTypeface(style.typeface);
			sample.setPadding(px(14), px(4), px(14), px(4));
			swatch.addView(sample, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
			tile.addView(swatch, new LinearLayout.LayoutParams(px(140), px(84)));

			var label = new TextView(this);
			label.setText(CaptionPrefs.STYLE_LABELS[i]);
			label.setTextColor(Color.WHITE);
			label.setTextSize(14);
			label.setGravity(Gravity.CENTER);
			label.setPadding(0, px(6), 0, 0);
			tile.addView(label);

			tile.setOnClickListener(v -> {
				CaptionPrefs.setStyle(this, key);
				refresh();
				sheet.dismiss();
			});

			var params = new GridLayout.LayoutParams();
			params.width = 0;
			params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1, 1f);
			params.setMargins(px(4), px(4), px(4), px(10));
			grid.addView(tile, params);
		}

		column.addView(grid, new ViewGroup.LayoutParams(-1, -2));
		sheet.setContentView(column);
		sheet.show();
	}
}
