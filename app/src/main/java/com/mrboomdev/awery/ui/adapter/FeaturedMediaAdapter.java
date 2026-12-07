package com.mrboomdev.awery.ui.adapter;

import static com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade;
import static com.mrboomdev.awery.app.AweryApp.getConfiguration;
import static com.mrboomdev.awery.app.AweryLifecycle.getContext;
import static com.mrboomdev.awery.app.AweryLifecycle.runOnUiThread;
import static com.mrboomdev.awery.util.NiceUtils.stream;

import android.annotation.SuppressLint;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.mrboomdev.awery.databinding.LayoutHeaderMainBinding;
import com.mrboomdev.awery.databinding.MediaCatalogFeaturedBinding;
import com.mrboomdev.awery.databinding.MediaCatalogFeaturedPagerBinding;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.data.CatalogTag;
import com.mrboomdev.awery.util.MediaUtils;
import com.mrboomdev.awery.util.ui.ViewUtil;
import com.mrboomdev.awery.util.ui.adapter.SingleViewAdapter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import java9.util.stream.Collectors;

public class FeaturedMediaAdapter extends SingleViewAdapter {
	private final List<CatalogMedia> items = new ArrayList<>();
	private LayoutHeaderMainBinding header;
	private final PagerAdapter adapter = new PagerAdapter();
	private android.widget.LinearLayout dashes;
	private int selectedPage;

	/** Short bars under the buttons, the current one is filled. Like a streaming service hero. */
	private void updateDashes() {
		if(dashes == null) return;
		var context = dashes.getContext();
		var density = context.getResources().getDisplayMetrics().density;
		var count = Math.min(items.size(), 8);

		if(dashes.getChildCount() != count) {
			dashes.removeAllViews();

			for(int i = 0; i < count; i++) {
				var dash = new View(context);
				var params = new android.widget.LinearLayout.LayoutParams((int) (28 * density), (int) (4 * density));
				params.setMarginEnd((int) (6 * density));
				dashes.addView(dash, params);
			}
		}

		for(int i = 0; i < count; i++) {
			var shape = new android.graphics.drawable.GradientDrawable();
			shape.setCornerRadius(4 * density);
			var base = com.google.android.material.color.MaterialColors.getColor(dashes,
					com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
			shape.setColor(i == selectedPage ? base : (base & 0x00FFFFFF) | 0x55000000);
			dashes.getChildAt(i).setBackground(shape);
		}
	}

	public LayoutHeaderMainBinding getHeader() {
		return header;
	}

	@SuppressLint("NotifyDataSetChanged")
	public void setItems(Collection<? extends CatalogMedia> items) {
		this.items.clear();
		var nine = new ArrayList<CatalogMedia>(items);
		this.items.addAll(nine.size() > 8 ? nine.subList(0, 8) : nine);
		adapter.notifyDataSetChanged();
		updateDashes();
	}

	@NonNull
	@Override
	public View onCreateView(@NonNull ViewGroup parent) {
		var inflater = LayoutInflater.from(parent.getContext());
		var binding = MediaCatalogFeaturedPagerBinding.inflate(inflater, parent, false);
		binding.pager.setAdapter(adapter);

		this.header = binding.header;
		setEnabled(isEnabled());

		if(getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
			binding.header.logo.setVisibility(View.GONE);
		}

		ViewUtil.setOnApplyUiInsetsListener(binding.headerWrapper, insets -> {
			ViewUtil.setTopMargin(binding.headerWrapper, insets.top);
			ViewUtil.setRightMargin(binding.headerWrapper, insets.right);
			ViewUtil.setLeftMargin(binding.headerWrapper, insets.left);
		}, parent);

		this.dashes = binding.dashes;
		binding.pager.registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
			@Override
			public void onPageSelected(int position) {
				selectedPage = position;
				updateDashes();
			}
		});

		updateDashes();

		return binding.getRoot();
	}

	public class PagerAdapter extends RecyclerView.Adapter<PagerViewHolder> {

		@NonNull
		@Override
		public PagerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			var inflater = LayoutInflater.from(parent.getContext());
			var binding = MediaCatalogFeaturedBinding.inflate(inflater, parent, false);
			var holder = new PagerViewHolder(binding);

			binding.getRoot().setOnClickListener(v -> MediaUtils.launchMediaActivity(
					parent.getContext(), holder.getItem()));

			binding.watch.setOnClickListener(v -> MediaUtils.launchMediaActivity(
					parent.getContext(), holder.getItem(), "watch"));

			binding.bookmark.setOnClickListener(v -> MediaUtils.openMediaBookmarkMenu(
					parent.getContext(), holder.getItem(), holder::refreshBookmark));

			binding.getRoot().setOnLongClickListener(v -> {
				var media = holder.getItem();
				var index = items.indexOf(media);

				MediaUtils.openMediaActionsMenu(parent.getContext(), media, () -> {
					MediaUtils.isMediaFiltered(media, isFiltered -> {
						if(!isFiltered) return;

						runOnUiThread(() -> {
							items.remove(index);
							notifyItemRemoved(index);
						});
					});
				});
				return true;
			});

			ViewUtil.setOnApplyUiInsetsListener(binding.leftSideBarrier, insets ->
					ViewUtil.setLeftMargin(binding.leftSideBarrier, insets.left), parent.getRootWindowInsets());

			ViewUtil.setOnApplyUiInsetsListener(binding.rightSideBarrier, insets ->
					ViewUtil.setRightMargin(binding.rightSideBarrier, insets.right), parent.getRootWindowInsets());

			ViewUtil.setOnApplyUiInsetsListener(binding.topSideBarrier, insets ->
					ViewUtil.setTopMargin(binding.topSideBarrier, insets.top), parent.getRootWindowInsets());

			return holder;
		}

		@Override
		public void onBindViewHolder(@NonNull PagerViewHolder holder, int position) {
			holder.bind(items.get(position));
		}

		@Override
		public int getItemCount() {
			if(!isEnabled()) {
				return 0;
			}

			return items.size();
		}
	}

	public static class PagerViewHolder extends RecyclerView.ViewHolder {
		private final MediaCatalogFeaturedBinding binding;
		private CatalogMedia item;

		public PagerViewHolder(@NonNull MediaCatalogFeaturedBinding binding) {
			super(binding.getRoot());
			this.binding = binding;
		}

		public View getView() {
			return binding.getRoot();
		}

		public CatalogMedia getItem() {
			return item;
		}

		@SuppressLint("SetTextI18n")
		/** The bookmark is filled while the title is in one of the user's lists. */
		void refreshBookmark() {
			var current = item;
			if(current == null) return;

			MediaUtils.loadBookmarkState(current, saved -> {
				if(current != item) return;
				binding.bookmark.setIcon(androidx.core.content.ContextCompat.getDrawable(binding.getRoot().getContext(),
						saved ? com.mrboomdev.awery.R.drawable.ic_bookmark_filled : com.mrboomdev.awery.R.drawable.ic_bookmark_outlined));
			});
		}

		public void bind(@NonNull CatalogMedia item) {
			binding.title.setText(item.getTitle());

			var description = item.description == null ? null :
					Html.fromHtml(item.description, Html.FROM_HTML_MODE_COMPACT).toString().trim();

			while(description != null && description.contains("\n\n")) {
				description = description.replaceAll("\n\n", "\n");
			}

			binding.description.setText(description);

			if(item.averageScore != null) {
				binding.metaSeparator.setVisibility(View.GONE);
				binding.status.setVisibility(View.VISIBLE);
				binding.status.setText(String.valueOf(item.averageScore));
			} else {
				binding.metaSeparator.setVisibility(View.GONE);
				binding.status.setVisibility(View.GONE);
			}

			var tagsCount = new AtomicInteger(0);

			var formattedTags = (item.genres != null ? (
					stream(item.genres)
							.filter(tag -> tagsCount.getAndAdd(1) < 3)
				) : (
					stream(item.tags)
							.filter(tag -> tagsCount.getAndAdd(1) < 3)
							.map(CatalogTag::getName)
			)).collect(Collectors.joining(", "));

			binding.tags.setText(formattedTags);

			binding.poster.setImageDrawable(null);
			binding.banner.setImageDrawable(null);

			if((getConfiguration(getContext(binding)).uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) {
				binding.metaSeparator.setShadowLayer(1, 0, 0, Color.BLACK);
				binding.tags.setShadowLayer(1, 0, 0, Color.BLACK);
				binding.status.setShadowLayer(1, 0, 0, Color.BLACK);
				binding.title.setShadowLayer(3, 0, 0, Color.BLACK);
				binding.description.setShadowLayer(2, 0, 0, Color.BLACK);
			} else {
				binding.metaSeparator.setShadowLayer(0, 0, 0, 0);
				binding.tags.setShadowLayer(0, 0, 0, 0);
				binding.status.setShadowLayer(0, 0, 0, 0);
				binding.title.setShadowLayer(0, 0, 0, 0);
				binding.description.setShadowLayer(0, 0, 0, 0);
			}

			this.item = item;

			// The tall, high resolution cover fills the hero on a phone, the wide banner is for landscape
			var portrait = getConfiguration(getContext(binding)).orientation != Configuration.ORIENTATION_LANDSCAPE;
			var artwork = portrait || item.banner == null
					? (item.poster.extraLarge != null ? item.poster.extraLarge : item.poster.large)
					: item.banner;

			Glide.with(binding.getRoot())
					.load(artwork != null ? artwork : item.banner)
					.into(new CustomTarget<Drawable>() {
						@Override
						public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
							if(item != PagerViewHolder.this.item) return;
							binding.banner.setImageDrawable(resource);
						}

						@Override
						public void onLoadCleared(@Nullable Drawable placeholder) {}
					});

			// The anime's own logo instead of plain text, when there is one
			binding.logo.setVisibility(View.GONE);
			binding.logo.setImageDrawable(null);
			binding.title.setVisibility(View.VISIBLE);

			new Thread(() -> {
				var url = com.mrboomdev.awery.extensions.support.anivexa.TitleLogo.find(binding.getRoot().getContext(), item.titles);
				if(url == null) return;

				runOnUiThread(() -> {
					if(item != PagerViewHolder.this.item) return;

					Glide.with(binding.getRoot()).load(url).into(new CustomTarget<Drawable>() {
						@Override
						public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
							if(item != PagerViewHolder.this.item) return;
							binding.logo.setImageDrawable(resource);
							binding.logo.setVisibility(View.VISIBLE);
							binding.title.setVisibility(View.GONE);
						}

						@Override
						public void onLoadCleared(@Nullable Drawable placeholder) {}
					});
				});
			}, "hero-logo").start();

			refreshBookmark();

			// "Continue watching E5" when something was started, otherwise "Play"
			binding.watch.setText("Watch episode 1");

			new Thread(() -> {
				var progress = com.mrboomdev.awery.app.AweryApp.getDatabase().getMediaProgressDao().get(item.globalId);
				if(progress == null || progress.lastEpisode == null || progress.lastEpisode < 1) return;

				var number = (int) (float) progress.lastEpisode;

				runOnUiThread(() -> {
					if(item == PagerViewHolder.this.item) binding.watch.setText("Continue watching E" + number);
				});
			}, "hero-progress").start();
		}
	}
}
