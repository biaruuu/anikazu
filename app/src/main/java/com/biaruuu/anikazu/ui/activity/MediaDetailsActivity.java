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
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.color.MaterialColors;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.extensions.support.anivexa.SeasonsApi;
import com.biaruuu.anikazu.ui.ThemeManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * "More Details", laid out like Crunchyroll's: the full synopsis, then Content Advisory, Duration, Audio and Subtitles.
 */
public class MediaDetailsActivity extends AppCompatActivity {
	private static final String EXTRA_TITLE = "title", EXTRA_DESCRIPTION = "description", EXTRA_AGE = "age",
			EXTRA_AUDIO = "audio", EXTRA_TAGS = "tags", EXTRA_EPISODES = "episodes", EXTRA_ID = "id";

	public static void launch(@NonNull Context context, @Nullable String title, @Nullable String description,
	                          @Nullable String age, @Nullable String audio, @NonNull List<String> tags,
	                          int episodes, int anilistId) {
		context.startActivity(new Intent(context, MediaDetailsActivity.class)
				.putExtra(EXTRA_TITLE, title)
				.putExtra(EXTRA_DESCRIPTION, description)
				.putExtra(EXTRA_AGE, age)
				.putExtra(EXTRA_AUDIO, audio)
				.putStringArrayListExtra(EXTRA_TAGS, new ArrayList<>(tags))
				.putExtra(EXTRA_EPISODES, episodes)
				.putExtra(EXTRA_ID, anilistId));
	}

	private int dp(int value) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		ThemeManager.apply(this);
		super.onCreate(savedInstanceState);
		WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

		var intent = getIntent();
		var title = intent.getStringExtra(EXTRA_TITLE);
		var description = intent.getStringExtra(EXTRA_DESCRIPTION);
		var age = intent.getStringExtra(EXTRA_AGE);
		var audio = intent.getStringExtra(EXTRA_AUDIO);
		var tags = intent.getStringArrayListExtra(EXTRA_TAGS);
		var episodes = intent.getIntExtra(EXTRA_EPISODES, 0);
		var anilistId = intent.getIntExtra(EXTRA_ID, -1);

		var root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundColor(MaterialColors.getColor(root, android.R.attr.colorBackground, 0xFF000000));

		var primary = MaterialColors.getColor(root, android.R.attr.textColorPrimary, 0xFFFFFFFF);
		var secondary = MaterialColors.getColor(root, android.R.attr.textColorSecondary, 0xFF999999);

		var bar = new FrameLayout(this);
		var close = new ImageButton(this);
		close.setImageResource(R.drawable.ic_round_close_24);
		close.setColorFilter(primary);
		close.setBackgroundResource(android.R.color.transparent);
		close.setContentDescription("Close");
		close.setOnClickListener(v -> finish());
		bar.addView(close, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.START | Gravity.CENTER_VERTICAL));

		var barTitle = new TextView(this);
		barTitle.setText(title);
		barTitle.setTextSize(20);
		barTitle.setTypeface(Typeface.DEFAULT_BOLD);
		barTitle.setTextColor(primary);
		barTitle.setSingleLine();
		barTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
		barTitle.setAlpha(0f);
		var barTitleParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
		barTitleParams.setMarginStart(dp(64));
		barTitleParams.setMarginEnd(dp(16));
		bar.addView(barTitle, barTitleParams);

		root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

		var column = new LinearLayout(this);
		column.setOrientation(LinearLayout.VERTICAL);
		column.setPadding(dp(16), dp(4), dp(16), dp(32));

		var scroll = new ScrollView(this);
		scroll.setClipToPadding(false);
		scroll.addView(column);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

		// The title in the bar fades in once the big one has scrolled away
		var bigTitle = new TextView(this);
		bigTitle.setText(title);
		bigTitle.setTextSize(26);
		bigTitle.setTypeface(Typeface.DEFAULT_BOLD);
		bigTitle.setTextColor(primary);
		column.addView(bigTitle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
			var fade = Math.max(0f, Math.min(1f, (y - bigTitle.getHeight() * .5f) / (bigTitle.getHeight() * .5f)));
			barTitle.setAlpha(fade);
		});

		if(description != null && !description.isBlank()) {
			var text = new TextView(this);
			text.setText(description);
			text.setTextSize(17);
			text.setLineSpacing(dp(4), 1f);
			text.setTextColor(primary);
			text.setPadding(0, dp(14), 0, 0);
			column.addView(text);
		}

		// Content Advisory: the age rating and what the themes of the show suggest
		var advisory = new StringBuilder();
		if(age != null && !age.isBlank()) advisory.append(age);
		var notes = advisoryFrom(tags);
		if(!notes.isEmpty()) advisory.append(advisory.length() > 0 ? "\n" : "").append(String.join(", ", notes));
		if(advisory.length() > 0) section(column, "Content Advisory", advisory.toString(), primary, secondary);

		var duration = section(column, "Duration", episodes > 0 ? episodes + (episodes == 1 ? " Episode" : " Episodes") : "", primary, secondary);

		var hasDub = audio != null && audio.contains("Dub");
		section(column, "Audio", hasDub ? "Japanese, English" : "Japanese", primary, secondary);
		section(column, "Subtitles", "English", primary, secondary);

		setContentView(root);

		// Same DM Sans as the page it opened from
		var family = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.dm_sans_family);

		if(family != null) {
			var regular = android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL);
			var bold = android.graphics.Typeface.create(family, android.graphics.Typeface.BOLD);
			bigTitle.setTypeface(bold);
			barTitle.setTypeface(bold);

			for(int i = 0; i < column.getChildCount(); i++) {
				if(column.getChildAt(i) instanceof TextView text && text != bigTitle) text.setTypeface(regular);
			}
		}

		ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
			var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
			v.setPadding(0, bars.top, 0, bars.bottom);
			return insets;
		});

		// The rest of the details come from AniList, laid out the way Crunchyroll's More Details page is
		if(anilistId > 0) {
			new Thread(() -> {
				try {
					var media = com.biaruuu.anikazu.extensions.support.anivexa.AniMedia.details(getApplicationContext(), anilistId);
					var rows = new java.util.LinkedHashMap<String, String>();

					var season = media.optString("season", "");
					var year = media.optInt("seasonYear", 0);
					if(!season.isEmpty() && year > 0) rows.put("Released", season.charAt(0) + season.substring(1).toLowerCase(java.util.Locale.ROOT) + " " + year);
					else if(year > 0) rows.put("Released", String.valueOf(year));

					var studios = media.optJSONObject("studios");
					var names = new java.util.ArrayList<String>();
					var nodes = studios == null ? null : studios.optJSONArray("nodes");
					for(int i = 0; nodes != null && i < nodes.length(); i++) names.add(nodes.getJSONObject(i).optString("name"));
					if(!names.isEmpty()) rows.put("Studio", String.join(", ", names));

					var source = media.optString("source", "");
					if(!source.isEmpty() && !source.equals("null")) rows.put("Source", pretty(source));

					var format = media.optString("format", "");
					var length = media.optInt("duration", 0);
					if(!format.isEmpty() && !format.equals("null")) rows.put("Format", pretty(format) + (length > 0 ? " \u2022 " + length + " min per episode" : ""));

					var status = media.optString("status", "");
					if(!status.isEmpty() && !status.equals("null")) rows.put("Status", pretty(status));

					var next = media.optJSONObject("nextAiringEpisode");
					if(next != null) {
						var date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
								.format(new java.util.Date(next.optLong("airingAt") * 1000));
						rows.put("Next Episode", "Episode " + next.optInt("episode") + " \u2022 " + date);
					}

					var score = media.optInt("averageScore", 0);
					if(score > 0) rows.put("Score", score + "% on AniList");

					var genres = media.optJSONArray("genres");
					var genreNames = new java.util.ArrayList<String>();
					for(int i = 0; genres != null && i < genres.length(); i++) genreNames.add(genres.getString(i));
					if(!genreNames.isEmpty()) rows.put("Genres", String.join(", ", genreNames));

					// The original manga or light novel, like Crunchyroll's link to the manga
					var relations = media.optJSONObject("relations");
					var edges = relations == null ? null : relations.optJSONArray("edges");
					var related = new java.util.ArrayList<String>();

					for(int i = 0; edges != null && i < edges.length(); i++) {
						var edge = edges.getJSONObject(i);
						var node = edge.optJSONObject("node");
						if(node == null || !"MANGA".equals(node.optString("type"))) continue;
						if(!"ADAPTATION".equals(edge.optString("relationType")) && !"SOURCE".equals(edge.optString("relationType"))) continue;

						var titles = node.optJSONObject("title");
						var name = titles == null ? "" : titles.optString("english", "");
						if(name.isEmpty() || name.equals("null")) name = titles == null ? "" : titles.optString("romaji", "");
						if(!name.isEmpty() && !related.contains(name)) related.add(name);
					}

					if(!related.isEmpty()) rows.put("Manga", String.join(", ", related));
					if(rows.isEmpty()) return;

					runOnUiThread(() -> {
						if(isDestroyed()) return;
						var family2 = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.dm_sans_family);

						for(var row : rows.entrySet()) {
							var value = section(column, row.getKey(), row.getValue(), primary, secondary);
							if(family2 != null && value != null) value.setTypeface(android.graphics.Typeface.create(family2, android.graphics.Typeface.NORMAL));
						}
					});
				} catch(Exception ignored) {}
			}, "details-anilist").start();
		}

		// Seasons and the total number of episodes come from AniList's franchise
		if(anilistId > 0) {
			new Thread(() -> {
				try {
					var seasons = SeasonsApi.load(getApplicationContext(), anilistId);
					int count = 0, total = 0;

					for(var season : seasons) {
						var format = season.format() == null ? "" : season.format();
						if(format.equals("MOVIE") || format.equals("OVA") || format.equals("SPECIAL") || format.equals("ONA")) continue;

						count++;
						total += Math.max(0, season.episodes());
					}

					if(count == 0) return;

					var line = count + (count == 1 ? " Season" : " Seasons") + (total > 0 ? ", " + total + (total == 1 ? " Episode" : " Episodes") : "");
					runOnUiThread(() -> {
						if(!isDestroyed() && duration != null) duration.setText(line);
					});
				} catch(Exception ignored) {}
			}, "details-seasons").start();
		}
	}

	@NonNull
	private static String pretty(@NonNull String value) {
		var words = value.toLowerCase(java.util.Locale.ROOT).split("_");
		var out = new StringBuilder();

		for(var word : words) {
			if(word.isEmpty()) continue;
			if(out.length() > 0) out.append(' ');
			out.append(word.equals("tv") ? "TV" : word.equals("ova") ? "OVA" : word.equals("ona") ? "ONA" : Character.toUpperCase(word.charAt(0)) + word.substring(1));
		}

		return out.toString();
	}

	/** One block: a white label, then the value in grey. Returns the value view so it can be changed later. */
	@Nullable
	private TextView section(@NonNull LinearLayout column, @NonNull String label, @NonNull String value, int primary, int secondary) {
		if(value.isEmpty()) value = "-";

		var head = new TextView(this);
		head.setText(label);
		head.setTextSize(16);
		head.setTextColor(primary);
		head.setPadding(0, dp(32), 0, dp(8));
		column.addView(head);

		var body = new TextView(this);
		body.setText(value);
		body.setTextSize(17);
		body.setLineSpacing(dp(3), 1f);
		body.setTextColor(secondary);
		column.addView(body);
		return body;
	}

	@NonNull
	private static List<String> advisoryFrom(@Nullable List<String> tags) {
		var notes = new LinkedHashSet<String>();
		if(tags == null) return new ArrayList<>();

		for(var tag : tags) {
			var name = tag.toLowerCase(java.util.Locale.ROOT);

			if(name.contains("gore") || name.contains("violence") || name.contains("war") || name.contains("torture")) notes.add("Violence");
			if(name.contains("ecchi") || name.contains("nudity") || name.contains("fan service") || name.contains("fanservice")) notes.add("Sexualized Imagery");
			if(name.contains("ecchi") || name.contains("harem")) notes.add("Suggestive Dialogue");
			if(name.contains("drugs")) notes.add("Drug Use");
			if(name.contains("alcohol")) notes.add("Alcohol");
			if(name.contains("smoking")) notes.add("Smoking");
			if(name.contains("suicide") || name.contains("rape") || name.contains("abuse")) notes.add("Mature Themes");
		}

		return new ArrayList<>(notes);
	}
}
