package com.mrboomdev.awery.ui.activity;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

import com.mrboomdev.awery.R;

/**
 * The system splash hands over at once to this screen, which plays its own animation so it looks the same on every
 * Android version: the logo pops in, the name slides up under it, then everything fades into the app.
 */
@SuppressLint("CustomSplashScreen")
public class SplashActivity extends AppCompatActivity {
	private final Handler handler = new Handler(Looper.getMainLooper());
	private boolean opened;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		SplashScreen.installSplashScreen(this);
		super.onCreate(savedInstanceState);

		var density = getResources().getDisplayMetrics().density;

		var root = new FrameLayout(this);
		root.setBackgroundColor(Color.BLACK);

		var column = new LinearLayout(this);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setGravity(Gravity.CENTER_HORIZONTAL);
		root.addView(column, new FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT,
				Gravity.CENTER));

		var icon = new ImageView(this);
		icon.setImageResource(R.mipmap.ic_launcher);
		icon.setScaleType(ImageView.ScaleType.FIT_CENTER);

		// The launcher icon has no mask of its own here, so round the corners like the home screen does
		icon.setOutlineProvider(new android.view.ViewOutlineProvider() {
			@Override
			public void getOutline(android.view.View view, android.graphics.Outline outline) {
				outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getWidth() * .26f);
			}
		});
		icon.setClipToOutline(true);
		column.addView(icon, new LinearLayout.LayoutParams((int) (150 * density), (int) (150 * density)));

		var name = new TextView(this);
		name.setText(getString(R.string.app_name));
		name.setTextColor(Color.WHITE);
		name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
		name.setTypeface(Typeface.DEFAULT_BOLD);
		name.setLetterSpacing(.04f);
		var nameParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		nameParams.topMargin = (int) (18 * density);
		column.addView(name, nameParams);

		setContentView(root);

		icon.setAlpha(0f);
		icon.setScaleX(.55f);
		icon.setScaleY(.55f);
		name.setAlpha(0f);
		name.setTranslationY(18 * density);

		// 1. The logo pops in
		icon.animate()
				.alpha(1f).scaleX(1f).scaleY(1f)
				.setDuration(520)
				.setInterpolator(new OvershootInterpolator(1.6f))
				.start();

		// 2. The name slides up
		name.animate()
				.alpha(1f).translationY(0f)
				.setStartDelay(380)
				.setDuration(420)
				.setInterpolator(new DecelerateInterpolator())
				.start();

		// 3. Everything grows a little and fades into the app
		handler.postDelayed(() -> column.animate()
				.alpha(0f).scaleX(1.25f).scaleY(1.25f)
				.setDuration(320)
				.setInterpolator(new AccelerateInterpolator())
				.withEndAction(this::openApp)
				.start(), 1500);

		// Never leave the user waiting if the animation gets interrupted
		handler.postDelayed(this::openApp, 3000);
	}

	@Override
	protected void onDestroy() {
		handler.removeCallbacksAndMessages(null);
		super.onDestroy();
	}

	private void openApp() {
		if(opened || isFinishing()) return;
		opened = true;

		startActivity(new Intent(this, MainActivity.class));
		finish();
		overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
	}
}
