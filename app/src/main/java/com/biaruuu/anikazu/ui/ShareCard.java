package com.biaruuu.anikazu.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.util.Toasts;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Draws the library as a 9:16 picture made for Instagram and Facebook stories: the lists with their counts, a collage
 * of posters and the app name. Nothing here needs the network except the poster downloads.
 */
public final class ShareCard {
	private static final int W = 1080, H = 1920;

	public record Section(String title, int count, List<String> posters) {}

	private ShareCard() {}

	/** Builds the picture in the background, then offers to share or save it. */
	public static void show(@NonNull Activity activity, @NonNull List<Section> sections) {
		if(sections.isEmpty()) {
			Toasts.info(activity, "Add something to your library first");
			return;
		}

		Toasts.info(activity, "Creating your story...");

		new Thread(() -> {
			Bitmap card;

			try {
				card = draw(activity, sections);
			} catch(Throwable t) {
				activity.runOnUiThread(() -> Toasts.error(activity, "Couldn't create the picture"));
				return;
			}

			var done = card;
			activity.runOnUiThread(() -> {
				if(!activity.isFinishing() && !activity.isDestroyed()) showSheet(activity, done);
			});
		}, "share-card").start();
	}

	private static void showSheet(@NonNull Activity activity, @NonNull Bitmap card) {
		var dp = activity.getResources().getDisplayMetrics().density;
		var accent = ThemeManager.accentColor(activity);

		var sheet = new BottomSheetDialog(activity);
		var column = new LinearLayout(activity);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setGravity(Gravity.CENTER_HORIZONTAL);
		column.setPadding((int) (16 * dp), (int) (16 * dp), (int) (16 * dp), (int) (20 * dp));

		var preview = new ImageView(activity);
		preview.setImageBitmap(card);
		preview.setAdjustViewBounds(true);
		preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
		column.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (380 * dp)));

		var row = new LinearLayout(activity);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER);
		var rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		rowParams.topMargin = (int) (16 * dp);
		column.addView(row, rowParams);

		addAction(activity, row, "Instagram", accent, () -> send(activity, card, "com.instagram.android"));
		addAction(activity, row, "Facebook", accent, () -> send(activity, card, "com.facebook.katana"));
		addAction(activity, row, "More", accent, () -> send(activity, card, null));
		addAction(activity, row, "Save", accent, () -> save(activity, card));

		sheet.setContentView(column);
		sheet.show();
	}

	private static void addAction(@NonNull Context context, @NonNull LinearLayout row, @NonNull String label, int accent, @NonNull Runnable action) {
		var dp = context.getResources().getDisplayMetrics().density;
		var button = new com.google.android.material.button.MaterialButton(context);
		button.setText(label);
		button.setAllCaps(false);
		button.setLetterSpacing(0);
		button.setTextColor(accent);
		button.setStrokeColor(android.content.res.ColorStateList.valueOf(accent));
		button.setStrokeWidth((int) (1.5f * dp));
		button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
		button.setCornerRadius((int) (24 * dp));
		button.setInsetTop(0);
		button.setInsetBottom(0);
		button.setOnClickListener(v -> action.run());

		var params = new LinearLayout.LayoutParams(0, (int) (44 * dp), 1);
		params.setMarginStart((int) (4 * dp));
		params.setMarginEnd((int) (4 * dp));
		row.addView(button, params);
	}

	@Nullable
	private static Uri toUri(@NonNull Context context, @NonNull Bitmap card) {
		try {
			var dir = new File(context.getCacheDir(), "share");
			//noinspection ResultOfMethodCallIgnored
			dir.mkdirs();

			var file = new File(dir, "anikazu-library.png");

			try(var out = new FileOutputStream(file)) {
				card.compress(Bitmap.CompressFormat.PNG, 100, out);
			}

			return androidx.core.content.FileProvider.getUriForFile(context, context.getPackageName() + ".share", file);
		} catch(Exception e) {
			return null;
		}
	}

	private static void send(@NonNull Activity activity, @NonNull Bitmap card, @Nullable String packageName) {
		var uri = toUri(activity, card);

		if(uri == null) {
			Toasts.error(activity, "Couldn't prepare the picture");
			return;
		}

		var intent = new Intent(Intent.ACTION_SEND)
				.setType("image/png")
				.putExtra(Intent.EXTRA_STREAM, uri)
				.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

		try {
			if(packageName != null) {
				activity.startActivity(intent.setPackage(packageName));
				return;
			}
		} catch(ActivityNotFoundException e) {
			Toasts.info(activity, "That app isn't installed, choose another one");
		}

		intent.setPackage(null);
		activity.startActivity(Intent.createChooser(intent, "Share your library"));
	}

	private static void save(@NonNull Activity activity, @NonNull Bitmap card) {
		if(Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
			send(activity, card, null);
			return;
		}

		try {
			var values = new ContentValues();
			values.put(MediaStore.Images.Media.DISPLAY_NAME, "Anikazu-library-" + System.currentTimeMillis() + ".png");
			values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
			values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Anikazu");

			var uri = activity.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
			if(uri == null) throw new IllegalStateException();

			try(var out = activity.getContentResolver().openOutputStream(uri)) {
				card.compress(Bitmap.CompressFormat.PNG, 100, out);
			}

			Toasts.info(activity, "Saved to Pictures/Anikazu");
		} catch(Exception e) {
			Toasts.error(activity, "Couldn't save the picture");
		}
	}

	@NonNull
	private static Bitmap draw(@NonNull Context context, @NonNull List<Section> sections) {
		var accent = ThemeManager.accentColor(context);
		var family = ResourcesCompat.getFont(context, R.font.dm_sans_family);
		var regular = family == null ? Typeface.DEFAULT : Typeface.create(family, Typeface.NORMAL);
		var bold = family == null ? Typeface.DEFAULT_BOLD : Typeface.create(family, Typeface.BOLD);

		var bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
		var canvas = new Canvas(bitmap);
		var paint = new Paint(Paint.ANTI_ALIAS_FLAG);

		// Background: near black, a little of the accent colour at the bottom, and a glow in the corner
		var deep = blend(accent, Color.BLACK, .78f);
		paint.setShader(new LinearGradient(0, 0, 0, H, new int[]{ 0xFF050608, 0xFF07090E, deep }, new float[]{ 0, .55f, 1 }, Shader.TileMode.CLAMP));
		canvas.drawRect(0, 0, W, H, paint);

		paint.setShader(new RadialGradient(W - 80, 80, 760, (accent & 0x00FFFFFF) | 0x59000000, 0x00000000, Shader.TileMode.CLAMP));
		canvas.drawRect(0, 0, W, H, paint);
		paint.setShader(null);

		// Title
		var total = 0;
		for(var section : sections) total += section.count();

		paint.setTypeface(bold);
		paint.setColor(accent);
		paint.setTextSize(34);
		paint.setLetterSpacing(.18f);
		canvas.drawText("MY ANIME LIST", 72, 150, paint);

		paint.setLetterSpacing(0);
		paint.setColor(Color.WHITE);
		paint.setTextSize(92);
		canvas.drawText("My Library", 72, 262, paint);

		paint.setTypeface(regular);
		paint.setColor(0xFFB0B4C0);
		paint.setTextSize(40);
		canvas.drawText(total + (total == 1 ? " title" : " titles") + " • " + sections.size() + (sections.size() == 1 ? " list" : " lists"), 72, 328, paint);

		// One card per list, up to four
		var shown = Math.min(4, sections.size());
		var gap = 20f;
		var cardW = (W - 144 - gap * (shown - 1)) / shown;
		var top = 392f;

		for(int i = 0; i < shown; i++) {
			var section = sections.get(i);
			var left = 72 + i * (cardW + gap);
			var rect = new RectF(left, top, left + cardW, top + 190);

			paint.setColor(0x24FFFFFF);
			canvas.drawRoundRect(rect, 28, 28, paint);

			paint.setTypeface(bold);
			paint.setColor(i == 0 ? accent : Color.WHITE);
			paint.setTextSize(72);
			paint.setTextAlign(Paint.Align.CENTER);
			canvas.drawText(String.valueOf(section.count()), rect.centerX(), top + 104, paint);

			paint.setTypeface(regular);
			paint.setColor(0xFFB0B4C0);
			paint.setTextSize(25);
			canvas.drawText(fit(section.title(), paint, cardW - 20), rect.centerX(), top + 154, paint);
			paint.setTextAlign(Paint.Align.LEFT);
		}

		// Poster collage: the first list first, then the others, 3 across and 3 down
		var posters = new ArrayList<String>();
		var depth = 0;

		while(posters.size() < 9 && depth < 9) {
			var added = false;

			for(var section : sections) {
				if(posters.size() >= 9) break;

				if(depth < section.posters().size()) {
					var url = section.posters().get(depth);
					if(url != null && !posters.contains(url)) posters.add(url);
					added = true;
				}
			}

			if(!added) break;
			depth++;
		}

		var posterW = 300f;
		var posterH = 450f;
		var posterGap = 24f;
		var columns = 3;
		var startX = (W - (columns * posterW + (columns - 1) * posterGap)) / 2;
		var startY = 650f;

		for(int i = 0; i < Math.min(9, posters.size()); i++) {
			var x = startX + (i % columns) * (posterW + posterGap);
			var y = startY + (i / columns) * (posterH + posterGap);
			var target = new RectF(x, y, x + posterW, y + posterH);

			Bitmap poster = null;

			try {
				poster = Glide.with(context).asBitmap().load(posters.get(i)).override(300, 450).centerCrop().submit().get(10, TimeUnit.SECONDS);
			} catch(Throwable ignored) {}

			var save = canvas.save();
			var clip = new Path();
			clip.addRoundRect(target, 26, 26, Path.Direction.CW);
			canvas.clipPath(clip);

			if(poster != null) canvas.drawBitmap(poster, null, target, null);
			else {
				paint.setColor(0xFF1B1D23);
				canvas.drawRect(target, paint);
			}

			canvas.restoreToCount(save);
		}

		// Footer: the app icon, its name and the date
		paint.setTypeface(bold);
		paint.setColor(Color.WHITE);
		paint.setTextSize(58);
		canvas.drawText("Anikazu", 72 + 132, 1778, paint);

		paint.setTypeface(regular);
		paint.setColor(0xFFB0B4C0);
		paint.setTextSize(30);
		canvas.drawText(new SimpleDateFormat("MMMM d, yyyy", Locale.US).format(new Date()), 72 + 132, 1826, paint);

		try {
			var icon = androidx.core.content.ContextCompat.getDrawable(context, R.mipmap.ic_launcher);

			if(icon != null) {
				var save = canvas.save();
				var clip = new Path();
				clip.addRoundRect(new RectF(72, 1722, 192, 1842), 30, 30, Path.Direction.CW);
				canvas.clipPath(clip);
				icon.setBounds(72, 1722, 192, 1842);
				icon.draw(canvas);
				canvas.restoreToCount(save);
			}
		} catch(Throwable ignored) {}

		return bitmap;
	}

	@NonNull
	private static String fit(@NonNull String text, @NonNull Paint paint, float width) {
		if(paint.measureText(text) <= width) return text;

		var cut = text;

		while(cut.length() > 1 && paint.measureText(cut + "…") > width) cut = cut.substring(0, cut.length() - 1);
		return cut + "…";
	}

	private static int blend(int from, int to, float amount) {
		return Color.rgb(
				(int) (Color.red(from) * (1 - amount) + Color.red(to) * amount),
				(int) (Color.green(from) * (1 - amount) + Color.green(to) * amount),
				(int) (Color.blue(from) * (1 - amount) + Color.blue(to) * amount));
	}
}
