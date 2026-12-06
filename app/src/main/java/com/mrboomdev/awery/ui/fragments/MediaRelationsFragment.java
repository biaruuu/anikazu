package com.mrboomdev.awery.ui.fragments;

import static com.mrboomdev.awery.app.AweryApp.toast;
import static com.mrboomdev.awery.app.AweryLifecycle.runOnUiThread;
import static com.mrboomdev.awery.util.ui.ViewUtil.dpPx;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.mrboomdev.awery.databinding.LayoutLoadingBinding;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi;
import com.mrboomdev.awery.util.MediaUtils;

import java.util.List;

/**
 * Lists every season, part, movie and ONA of the franchise, found by following AniList prequel/sequel links.
 */
public class MediaRelationsFragment extends Fragment {
	private CatalogMedia media;
	private LayoutLoadingBinding loading;
	private LinearLayout list;
	private boolean loaded;

	public MediaRelationsFragment(CatalogMedia media) {
		this.media = media;
	}

	public MediaRelationsFragment() {
		this(null);
	}

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
		var root = new android.widget.FrameLayout(inflater.getContext());

		loading = LayoutLoadingBinding.inflate(inflater, root, false);
		root.addView(loading.getRoot());

		var scroll = new ScrollView(inflater.getContext());
		scroll.setVisibility(View.GONE);
		scroll.setClipToPadding(false);

		list = new LinearLayout(inflater.getContext());
		list.setOrientation(LinearLayout.VERTICAL);
		list.setPadding(dpPx(16), dpPx(16), dpPx(16), dpPx(24));
		scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		root.addView(scroll, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		showMessage(null, null);
		load(scroll);
		return root;
	}

	private void showMessage(@Nullable String title, @Nullable String message) {
		if(title == null) {
			loading.info.setVisibility(View.GONE);
			loading.progressBar.setVisibility(View.VISIBLE);
		} else {
			loading.title.setText(title);
			loading.message.setText(message);
			loading.info.setVisibility(View.VISIBLE);
			loading.progressBar.setVisibility(View.GONE);
		}

		loading.getRoot().setVisibility(View.VISIBLE);
	}

	private void load(View scroll) {
		var anilistId = media != null ? media.getId("anilist") : null;

		if(anilistId == null) {
			showMessage("No seasons", "This title isn't linked to AniList");
			return;
		}

		var context = requireContext().getApplicationContext();

		new Thread(() -> {
			try {
				var seasons = SeasonsApi.load(context, Integer.parseInt(anilistId));

				runOnUiThread(() -> {
					if(!isAdded()) return;

					if(seasons.size() <= 1) {
						showMessage("Only one season", "No other seasons or movies were found for this title");
						return;
					}

					bind(seasons, Integer.parseInt(anilistId));
					loading.getRoot().setVisibility(View.GONE);
					scroll.setVisibility(View.VISIBLE);
					loaded = true;
				});
			} catch(Throwable t) {
				runOnUiThread(() -> {
					if(isAdded()) showMessage("Failed to load seasons", String.valueOf(t.getMessage()));
				});
			}
		}, "Seasons-loader").start();
	}

	private void bind(@NonNull List<SeasonsApi.Season> seasons, int currentId) {
		list.removeAllViews();
		int number = 0;

		for(var season : seasons) {
			var isMovie = "MOVIE".equals(season.format());
			if(!isMovie) number++;

			var row = new LinearLayout(requireContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(0, dpPx(8), 0, dpPx(8));
			row.setClickable(true);
			row.setFocusable(true);

			var cover = new ImageView(requireContext());
			cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
			row.addView(cover, new LinearLayout.LayoutParams(dpPx(60), dpPx(86)));
			if(season.cover() != null) Glide.with(this).load(season.cover()).into(cover);

			var texts = new LinearLayout(requireContext());
			texts.setOrientation(LinearLayout.VERTICAL);
			var textParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			textParams.leftMargin = dpPx(14);
			row.addView(texts, textParams);

			var isCurrent = season.id() == currentId;
			var label = new TextView(requireContext());
			label.setText(season.title());
			label.setTextSize(16);
			label.setMaxLines(2);
			label.setEllipsize(android.text.TextUtils.TruncateAt.END);
			if(isCurrent) label.setTypeface(label.getTypeface(), Typeface.BOLD);
			texts.addView(label);

			var kind = isMovie ? "Movie" : (season.format() == null ? "Series" : "Season " + number);
			var details = new StringBuilder(kind);
			if(season.episodes() > 0) details.append(" • ").append(season.episodes()).append(season.episodes() == 1 ? " episode" : " episodes");
			if(season.sortKey() > 0) details.append(" • ").append(season.sortKey() / 10000);
			if(isCurrent) details.append(" • Viewing now");

			var sub = new TextView(requireContext());
			sub.setText(details);
			sub.setTextSize(13);
			sub.setAlpha(.7f);
			texts.addView(sub);

			row.setOnClickListener(v -> open(season, isCurrent));
			list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		}
	}

	private void open(@NonNull SeasonsApi.Season season, boolean isCurrent) {
		if(isCurrent) return;
		var context = requireContext().getApplicationContext();
		var activityContext = requireContext();

		new Thread(() -> {
			try {
				var target = SeasonsApi.loadMedia(context, season.id());
				runOnUiThread(() -> MediaUtils.launchMediaActivity(activityContext, target));
			} catch(Throwable t) {
				runOnUiThread(() -> toast("Failed to open: " + t.getMessage(), 1));
			}
		}, "Seasons-open").start();
	}
}
