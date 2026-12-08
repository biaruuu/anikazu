package com.mrboomdev.awery.ui.activity;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

@SuppressLint("CustomSplashScreen")
public class SplashActivity extends AppCompatActivity {
	private boolean opened;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		var splash = SplashScreen.installSplashScreen(this);
		super.onCreate(savedInstanceState);

		// Hold the logo for a moment, then pop it out like Crunchyroll does and open the app
		var start = SystemClock.uptimeMillis();
		splash.setKeepOnScreenCondition(() -> SystemClock.uptimeMillis() - start < 700);

		splash.setOnExitAnimationListener(provider -> {
			var view = provider.getView();

			// On a warm start the system has no icon view and getIconView() itself throws
			android.view.View icon = null;
			try { icon = provider.getIconView(); } catch(Exception ignored) {}
			final var logo = icon;

			if(view == null) {
				provider.remove();
				openApp();
				return;
			}

			// The icon view can be missing, for example when the app was already warm
			if(logo != null) {
				logo.animate()
						.scaleX(.88f).scaleY(.88f)
						.setDuration(140)
						.withEndAction(() -> logo.animate()
								.scaleX(1.5f).scaleY(1.5f).alpha(0)
								.setDuration(360)
								.setInterpolator(new AccelerateInterpolator())
								.start())
						.start();
			}

			view.animate()
					.alpha(0)
					.setStartDelay(260)
					.setDuration(300)
					.setInterpolator(new OvershootInterpolator(0f))
					.withEndAction(() -> {
						provider.remove();
						openApp();
					})
					.start();
		});

		// If the system never plays the exit animation, don't leave the user waiting
		new Handler(Looper.getMainLooper()).postDelayed(this::openApp, 2500);
	}

	private void openApp() {
		if(opened || isFinishing()) return;
		opened = true;

		startActivity(new Intent(this, MainActivity.class));
		finish();
		overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
	}
}
