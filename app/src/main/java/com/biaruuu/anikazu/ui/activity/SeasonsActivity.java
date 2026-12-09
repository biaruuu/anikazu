package com.biaruuu.anikazu.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.color.MaterialColors;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.extensions.support.anivexa.SeasonsApi;
import com.biaruuu.anikazu.ui.ThemeManager;
import com.biaruuu.anikazu.util.MediaUtils;
import com.biaruuu.anikazu.util.Toasts;

import java.util.List;

/** Every season, OVA, special and movie of a franchise in one list. The one being watched is highlighted. */
public class SeasonsActivity extends AppCompatActivity {
	private static final String EXTRA_ID = "anilist_id";

	public static void launch(@NonNull Context context, int anilistId) {
		context.startActivity(new Intent(context, SeasonsActivity.class).putExtra(EXTRA_ID, anilistId));
	}

	private int dp(int value) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		ThemeManager.apply(this);
		super.onCreate(savedInstanceState);
		WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

		var currentId = getIntent().getIntExtra(EXTRA_ID, -1);

		var root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundColor(MaterialColors.getColor(root, android.R.attr.colorBackground, 0xFF000000));

		var bar = new FrameLayout(this);
		var close = new ImageButton(this);
		close.setImageResource(R.drawable.ic_round_close_24);
		close.setColorFilter(MaterialColors.getColor(root, android.R.attr.textColorPrimary, 0xFFFFFFFF));
		close.setBackgroundResource(android.R.color.transparent);
		close.setContentDescription("Close");
		close.setOnClickListener(v -> finish());
		bar.addView(close, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.START | Gravity.CENTER_VERTICAL));

		var title = new TextView(this);
		title.setText("Seasons");
		title.setTextSize(20);
		title.setTypeface(Typeface.DEFAULT_BOLD);
		title.setTextColor(MaterialColors.getColor(root, android.R.attr.textColorPrimary, 0xFFFFFFFF));
		bar.addView(title, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

		root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

		var list = new LinearLayout(this);
		list.setOrientation(LinearLayout.VERTICAL);
		list.setPadding(0, dp(8), 0, dp(24));

		var scroll = new ScrollView(this);
		scroll.addView(list);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

		var progress = new ProgressBar(this);
		list.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(80)));

		setContentView(root);

		ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
			var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
			v.setPadding(0, bars.top, 0, bars.bottom);
			return insets;
		});

		new Thread(() -> {
			try {
				var seasons = SeasonsApi.load(getApplicationContext(), currentId);
				runOnUiThread(() -> show(list, seasons, currentId));
			} catch(Exception e) {
				runOnUiThread(() -> {
					list.removeAllViews();
					Toasts.error(this, "Couldn't load the seasons");
				});
			}
		}, "seasons-page").start();
	}

	private void show(@NonNull LinearLayout list, @NonNull List<SeasonsApi.Season> seasons, int currentId) {
		list.removeAllViews();

		var primary = MaterialColors.getColor(list, android.R.attr.textColorPrimary, 0xFFFFFFFF);
		var secondary = MaterialColors.getColor(list, android.R.attr.textColorSecondary, 0xFF999999);
		var accent = MaterialColors.getColor(list, androidx.appcompat.R.attr.colorPrimary, 0xFFFF9800);

		int number = 0;

		for(var season : seasons) {
			var format = season.format() == null ? "" : season.format();

			String label = switch(format) {
				case "MOVIE" -> "Movie";
				case "OVA" -> "SP: OVA";
				case "SPECIAL" -> "SP: Special";
				case "ONA" -> "SP: ONA";
				default -> "Season " + (++number);
			};

			var name = season.title() == null ? "" : season.title();
			var episodes = season.episodes() > 0
					? season.episodes() + (season.episodes() == 1 ? " Episode" : " Episodes") : "";

			var row = new LinearLayout(this);
			row.setOrientation(LinearLayout.VERTICAL);
			row.setPadding(dp(20), dp(14), dp(20), dp(14));

			var outValue = new TypedValue();
			getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
			row.setBackgroundResource(outValue.resourceId);

			var current = season.id() == currentId;

			var head = new TextView(this);
			head.setText(label + (episodes.isEmpty() ? "" : "  —  " + episodes));
			head.setTextSize(18);
			head.setTypeface(Typeface.DEFAULT_BOLD);
			head.setTextColor(current ? accent : primary);
			row.addView(head);

			if(!name.isEmpty()) {
				var sub = new TextView(this);
				sub.setText(name);
				sub.setTextSize(13);
				sub.setMaxLines(1);
				sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
				sub.setTextColor(current ? accent : secondary);
				row.addView(sub);
			}

			row.setOnClickListener(v -> {
				if(current) {
					finish();
					return;
				}

				Toasts.info(this, "Opening " + label + "…");

				new Thread(() -> {
					try {
						var target = SeasonsApi.loadMedia(getApplicationContext(), season.id());

						runOnUiThread(() -> {
							MediaUtils.launchMediaActivity(this, target, MediaUtils.ACTION_WATCH);
							finish();
						});
					} catch(Exception e) {
						runOnUiThread(() -> Toasts.error(this, "Couldn't open that season"));
					}
				}, "season-open").start();
			});

			list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT));
		}
	}
}
