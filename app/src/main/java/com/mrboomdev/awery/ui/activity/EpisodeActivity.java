package com.mrboomdev.awery.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.mrboomdev.awery.databinding.ActivityEpisodeBinding;
import com.mrboomdev.awery.extensions.ExtensionProvider;
import com.mrboomdev.awery.extensions.data.CatalogEpisode;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.ui.ThemeManager;
import com.mrboomdev.awery.ui.fragments.MediaPlayFragment;
import com.mrboomdev.awery.util.MediaUtils;
import com.mrboomdev.awery.util.Toasts;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * An episode's own page: its artwork, the title and description, the next episode and a way back to the full list.
 * Pressing play starts the player.
 */
public class EpisodeActivity extends AppCompatActivity {
	private record Session(CatalogMedia media, ExtensionProvider source, List<CatalogEpisode> episodes) {}

	private static Session session;
	private static int pending;

	private ActivityEpisodeBinding binding;
	private CatalogEpisode current;

	public static void open(@NonNull Context context, @NonNull CatalogMedia media, @Nullable ExtensionProvider source,
	                        @NonNull CatalogEpisode episode, @NonNull ArrayList<CatalogEpisode> episodes) {
		var sorted = new ArrayList<>(episodes);
		sorted.sort(Comparator.comparingDouble(CatalogEpisode::getNumber));

		session = new Session(media, source, sorted);
		pending = sorted.indexOf(episode);
		if(pending < 0) pending = 0;

		var intent = new Intent(context, EpisodeActivity.class);
		if(!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		context.startActivity(intent);
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		ThemeManager.apply(this);
		super.onCreate(savedInstanceState);

		if(session == null || session.episodes().isEmpty()) {
			finish();
			return;
		}

		WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
		binding = ActivityEpisodeBinding.inflate(getLayoutInflater());
		setContentView(binding.getRoot());

		ViewCompat.setOnApplyWindowInsetsListener(binding.episodeRoot, (v, insets) -> {
			var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
			v.setPadding(0, 0, 0, bars.bottom);
			binding.episodeBack.setTranslationY(bars.top);
			binding.episodeArtHolder.setPadding(0, bars.top, 0, 0);
			return insets;
		});

		binding.episodeBack.setOnClickListener(v -> finish());
		binding.allEpisodes.setOnClickListener(v -> finish());
		binding.episodePlay.setOnClickListener(v -> play());
		binding.episodeArt.setOnClickListener(v -> play());

		binding.episodeDownload.setOnClickListener(v -> Toasts.info(this, "Download is coming soon"));

		binding.episodeMore.setOnClickListener(v -> {
			var menu = new PopupMenu(this, v);
			menu.getMenu().add(0, 0, 0, "Share");

			menu.setOnMenuItemClickListener(item -> {
				MediaUtils.shareMedia(this, session.media());
				return true;
			});

			menu.show();
		});

		show(pending);
	}

	private void play() {
		if(current == null) return;

		var episodes = new ArrayList<>(session.episodes());
		MediaPlayFragment.startPlayback(this, session.media(), session.source(), current, episodes);
	}

	private void show(int index) {
		var episodes = session.episodes();
		if(index < 0 || index >= episodes.size()) return;

		current = episodes.get(index);
		var media = session.media();
		var number = (int) current.getNumber();

		binding.episodeSeries.setText(media.getTitle());

		var name = current.getTitle() == null ? "" : current.getTitle().trim();
		binding.episodeTitle.setText("E" + number + (name.isEmpty() ? "" : " - " + name.replaceFirst("^\\d+[.:)\\s-]+\\s*", "")));

		var year = media.releaseDate != null ? String.valueOf(media.releaseDate.get(java.util.Calendar.YEAR)) : "";
		binding.episodeFormat.setText(media.type == CatalogMedia.MediaType.MOVIE ? "Movie" : "TV");

		var meta = new StringBuilder("• Sub • Dub");
		if(current.getMeta() != null && !current.getMeta().isBlank()) meta.append(" • ").append(current.getMeta().trim());
		if(!year.isEmpty()) meta.append(" • ").append(year);
		binding.episodeMeta.setText(meta);

		var description = current.getDescription();
		binding.episodeDescription.setText(description == null ? "" : android.text.Html.fromHtml(description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim());
		binding.episodeDescription.setVisibility(binding.episodeDescription.getText().length() == 0 ? View.GONE : View.VISIBLE);

		var art = current.getBanner() != null ? current.getBanner() : media.getBestBanner();
		if(art != null) Glide.with(binding.episodeArt).load(art).into(binding.episodeArt);
		else binding.episodeArt.setImageDrawable(null);

		// The next one
		if(index + 1 < episodes.size()) {
			var next = episodes.get(index + 1);
			var nextName = next.getTitle() == null ? "" : next.getTitle().trim();

			binding.nextSection.setVisibility(View.VISIBLE);
			binding.nextTitle.setText((int) next.getNumber() + ". " + nextName.replaceFirst("^\\d+[.:)\\s-]+\\s*", ""));

			var duration = next.getMeta() == null ? "" : next.getMeta().trim();
			binding.nextDuration.setText(duration);
			binding.nextDuration.setVisibility(duration.isEmpty() ? View.GONE : View.VISIBLE);

			var nextArt = next.getBanner() != null ? next.getBanner() : media.getBestBanner();
			if(nextArt != null) Glide.with(binding.nextArt).load(nextArt).into(binding.nextArt);
			else binding.nextArt.setImageDrawable(null);

			binding.nextCard.setOnClickListener(v -> show(index + 1));
		} else {
			binding.nextSection.setVisibility(View.GONE);
		}
	}
}
