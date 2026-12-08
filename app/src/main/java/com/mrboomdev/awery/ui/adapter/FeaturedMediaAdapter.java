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

	private static final long SLIDE_MS = 5_000;
	private androidx.viewpager2.widget.ViewPager2 pager;
	private android.animation.ValueAnimator countdown;
	private boolean dragging;

	private static android.graphics.drawable.GradientDrawable bar(float radius, int color) {
		var shape = new android.graphics.drawable.GradientDrawable();
		shape.setCornerRadius(radius);
		shape.setColor(color);
		return shape;
	}

	/**
	 * Short bars under the buttons. The current one fills up over five seconds, then the hero slides on.
	 * Dragging the hero pauses it. Colours come from the theme.
	 */
	private void updateDashes() {
		if(dashes == null) return;
		var context = dashes.getContext();
		var density = context.getResources().getDisplayMetrics().density;
		var count = Math.min(items.size(), 8);
		var base = com.google.android.material.color.MaterialColors.getColor(dashes,
				com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
		var accent = com.google.android.material.color.MaterialColors.getColor(dashes,
				androidx.appcompat.R.attr.colorPrimary, Color.WHITE);

		// Fat dashes like Crunchyroll's, narrower when there are many so they always fit
		var gap = 8 * density;
		var available = context.getResources().getDisplayMetrics().widthPixels - 32 * density;
		var width = Math.min(40 * density, (available - (count - 1) * gap) / Math.max(1, count));

		if(dashes.getChildCount() != count) {
			dashes.removeAllViews();

			for(int i = 0; i < count; i++) {
				var holder = new android.widget.FrameLayout(context);
				holder.setBackground(bar(4 * density, (base & 0x00FFFFFF) | 0xD9000000));

				var fill = new View(context);
				fill.setBackground(bar(4 * density, accent));
				fill.setPivotX(0);
				fill.setScaleX(0);
				holder.addView(fill, new android.widget.FrameLayout.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

				var params = new android.widget.LinearLayout.LayoutParams((int) width, (int) (7 * density));
				params.setMarginEnd(i == count - 1 ? 0 : (int) gap);
				dashes.addView(holder, params);
			}
		}

		for(int i = 0; i < count; i++) {
			var fill = ((ViewGroup) dashes.getChildAt(i)).getChildAt(0);
			fill.setScaleX(0);
		}

		restartCountdown();
	}

	private void restartCountdown() {
		if(countdown != null) {
			countdown.removeAllListeners();
			countdown.cancel();
			countdown = null;
		}

		if(dashes == null || pager == null) return;
		var count = Math.min(items.size(), 8);
		if(count < 2 || selectedPage >= count || dragging) return;

		var fill = ((ViewGroup) dashes.getChildAt(selectedPage)).getChildAt(0);
		fill.setScaleX(0);

		countdown = android.animation.ValueAnimator.ofFloat(0f, 1f);
		countdown.setDuration(SLIDE_MS);
		countdown.setInterpolator(new android.view.animation.LinearInterpolator());
		countdown.addUpdateListener(animation -> fill.setScaleX((float) animation.getAnimatedValue()));

		countdown.addListener(new android.animation.AnimatorListenerAdapter() {
			@Override
			public void onAnimationEnd(android.animation.Animator animation) {
				// Not on screen (another tab, a screen on top): wait, don't slide where nobody looks
				if(dashes == null || pager == null || !dashes.isShown()) {
					if(dashes != null) dashes.postDelayed(FeaturedMediaAdapter.this::restartCountdown, 1000);
					return;
				}

				pager.setCurrentItem((selectedPage + 1) % count, true);
			}
		});

		countdown.start();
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
		com.mrboomdev.awery.util.MediaExtras.prefetch(this.items);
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
		this.pager = binding.pager;

		binding.pager.registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
			@Override
			public void onPageSelected(int position) {
				selectedPage = position;
				updateDashes();
			}

			@Override
			public void onPageScrollStateChanged(int state) {
				// Holding or dragging the hero pauses the countdown, letting go starts it again
				if(state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_DRAGGING) {
					dragging = true;
					restartCountdown();
				} else if(state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE && dragging) {
					dragging = false;
					restartCountdown();
				}
			}
		});

		binding.dashes.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
			@Override
			public void onViewAttachedToWindow(@NonNull View v) {
				restartCountdown();
			}

			@Override
			public void onViewDetachedFromWindow(@NonNull View v) {
				if(countdown != null) {
					countdown.removeAllListeners();
					countdown.cancel();
				}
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

		private void bindExtras(com.mrboomdev.awery.util.MediaExtras.Extras extras) {
			binding.audioBadge.setText(extras.rating());
			binding.audioBadge.setVisibility(extras.rating() == null ? View.GONE : View.VISIBLE);

			// No dub data means subtitled only, every anime has subtitles
			binding.status.setText(extras.audio() == null ? "Subtitled" : extras.audio());
			binding.status.setVisibility(View.VISIBLE);
			binding.metaSeparator.setVisibility(View.VISIBLE);
			binding.metaSeparatorStart.setVisibility(extras.rating() == null ? View.GONE : View.VISIBLE);
		}

		public void bind(@NonNull CatalogMedia item) {
			binding.title.setText(item.getTitle());

			var description = item.description == null ? null :
					Html.fromHtml(item.description, Html.FROM_HTML_MODE_COMPACT).toString().trim();

			while(description != null && description.contains("\n\n")) {
				description = description.replaceAll("\n\n", "\n");
			}

			binding.description.setText(description);

			// Must be set first: the extras can arrive at once when they are cached
			this.item = item;

			// Age rating and "Dub | Sub" like Crunchyroll, always there: the estimate first, the real data when it arrives
			bindExtras(com.mrboomdev.awery.util.MediaExtras.quick(item));

			com.mrboomdev.awery.util.MediaExtras.load(getContext(binding), item, extras -> {
				if(item != PagerViewHolder.this.item) return;
				bindExtras(extras);
			});

			// Genres first, then the themes, like Crunchyroll's long list
			var all = new java.util.LinkedHashSet<String>();
			if(item.genres != null) all.addAll(item.genres);
			if(item.tags != null) for(var tag : item.tags) if(tag.getName() != null) all.add(tag.getName());

			var formattedTags = String.join(", ", new java.util.ArrayList<>(all).subList(0, Math.min(7, all.size())));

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

			// Straight into the ImageView so Glide owns the bitmap lifetime (no recycled bitmap while drawing)
			Glide.with(binding.banner)
					.load(artwork != null ? artwork : item.banner)
					.override(1080, 1350)
					.into(binding.banner);

			// Swap in a sharper picture (TMDB, up to 1920 pixels) once it has loaded. The cover is shown meanwhile
			new Thread(() -> {
				var url = com.mrboomdev.awery.extensions.support.anivexa.TitleLogo.backdrop(binding.getRoot().getContext(), item.titles);
				if(url == null) return;

				runOnUiThread(() -> {
					if(item != PagerViewHolder.this.item) return;

					Glide.with(binding.banner).load(url).override(1080, 1350).into(binding.banner);
				});
			}, "hero-art").start();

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
			binding.watch.setText("Start Watching E1");

			new Thread(() -> {
				var progress = com.mrboomdev.awery.app.AweryApp.getDatabase().getMediaProgressDao().get(item.globalId);
				if(progress == null || progress.lastEpisode == null || progress.lastEpisode < 1) return;

				var number = (int) (float) progress.lastEpisode;

				runOnUiThread(() -> {
					if(item == PagerViewHolder.this.item) binding.watch.setText("Continue Watching E" + number);
				});
			}, "hero-progress").start();
		}
	}
}
