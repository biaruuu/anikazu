package com.biaruuu.anikazu.ui.activity.player;

import static com.biaruuu.anikazu.app.AweryLifecycle.cancelDelayed;
import static com.biaruuu.anikazu.app.AweryLifecycle.runDelayed;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.StringRes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.data.settings.AwerySettings;
import com.biaruuu.anikazu.databinding.PopupSimpleHeaderBinding;
import com.biaruuu.anikazu.databinding.PopupSimpleItemBinding;
import com.biaruuu.anikazu.extensions.data.CatalogSubtitle;
import com.biaruuu.anikazu.extensions.data.CatalogVideo;
import com.biaruuu.anikazu.sdk.util.StringUtils;
import com.biaruuu.anikazu.util.ui.adapter.SimpleAdapter;
import com.biaruuu.anikazu.util.ui.adapter.SingleViewAdapter;
import com.biaruuu.anikazu.util.ui.dialog.DialogUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class PlayerActivityController {
	private static final int SHOW_UI_FOR_MILLIS = 3_000;
	private final Set<String> lockedUiReasons = new HashSet<>();
	private final PlayerActivity activity;
	private final Runnable hideUiRunnable;
	private boolean isUiFadeLocked, isUiVisible;
	private boolean dim;

	public PlayerActivityController(PlayerActivity activity) {
		this.dim = AwerySettings.getInstance().getBoolean(AwerySettings.player.DIM_SCREEN);
		this.activity = activity;

		this.hideUiRunnable = () -> {
			if(!isUiVisible) return;

			activity.setButtonsClickability(false);

			ObjectAnimator.ofFloat(
					activity.binding.uiOverlay,
					"alpha",
					1, 0).start();

			ObjectAnimator.ofFloat(
					activity.binding.darkOverlay,
					"alpha",
					dim ? .6f : 0, 0).start();

			activity.liftSubtitles(false);
			isUiVisible = false;
		};
	}

	@SuppressLint("SetTextI18n")
	@OptIn(markerClass = UnstableApi.class)
	public void updateTimers() {
		var position = activity.player.getCurrentPosition();
		var duration = activity.player.getDuration();

		activity.binding.slider.setPosition(position);

		activity.binding.slider.setBufferedPosition(
				activity.player.getBufferedPosition());

		activity.binding.timer.setText(
				StringUtils.formatClock(position) + " / " +
				StringUtils.formatClock(duration));
	}

	public void addLockedUiReason(String reason) {
		if(lockedUiReasons.isEmpty()) {
			setIsUiFadeLocked(true);
		}

		lockedUiReasons.add(reason);
	}

	public void removeLockedUiReason(String reason) {
		lockedUiReasons.remove(reason);

		if(lockedUiReasons.isEmpty()) {
			setIsUiFadeLocked(false);
		}
	}

	private void setIsUiFadeLocked(boolean isLocked) {
		if(isLocked == this.isUiFadeLocked) return;
		this.isUiFadeLocked = isLocked;

		if(!isLocked) showUiTemporarily();
		else cancelDelayed(hideUiRunnable);
	}

	public void toggleUiVisibility() {
		if(!isUiVisible) {
			if(isUiFadeLocked) {
				showUi();
			} else {
				showUiTemporarily();
			}
		} else {
			hideUi();
		}
	}

	public void showUi() {
		this.isUiVisible = true;

		activity.setButtonsClickability(true);
		activity.liftSubtitles(true);

		ObjectAnimator.ofFloat(
				activity.binding.uiOverlay,
				"alpha",
				0, 1).setDuration(222).start();

		if(dim) {
			ObjectAnimator.ofFloat(
					activity.binding.darkOverlay,
					"alpha", 0, .6f).setDuration(222).start();
		}
	}

	public void hideUi() {
		hideUiRunnable.run();
	}

	public void showUiTemporarily() {
		if(isUiFadeLocked) return;

		if(!isUiVisible) {
			showUi();
		}

		cancelDelayed(hideUiRunnable);
		runDelayed(hideUiRunnable, SHOW_UI_FOR_MILLIS);
	}

	@OptIn(markerClass = UnstableApi.class)
	public void openScaleSettingsDialog() {
		final var dialog = new AtomicReference<Dialog>();

		var recycler = new RecyclerView(activity);
		recycler.setVerticalScrollBarEnabled(false);
		recycler.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.VERTICAL, false));

		var sheet = new BottomSheetDialog(activity);
		dialog.set(sheet);

		var headerAdapter = SingleViewAdapter.fromBindingDynamic(parent -> {
			var inflater = activity.getLayoutInflater();
			var binding = PopupSimpleHeaderBinding.inflate(inflater, parent, false);
			binding.text.setText("Select video aspect ratio");
			return binding;
		});

		enum Mode { FIT, FILL, ZOOM }

		var items = new LinkedHashMap<PopupItem, Mode>() {{
			put(new PopupItem(R.string.fit), Mode.FIT);
			put(new PopupItem(R.string.fill), Mode.FILL);
			put(new PopupItem(R.string.zoom), Mode.ZOOM);
		}};

		var itemsAdapter = new SimpleAdapter<>(parent -> {
			var binding = PopupSimpleItemBinding.inflate(
					activity.getLayoutInflater(), parent, false);

			return new PopupItemHolder(binding, item -> {
				var action = items.get(item);

				if(action == null) {
					throw new NullPointerException("Action was null");
				}

				activity.binding.aspectRatioFrame.setResizeMode(switch(action) {
					case FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT;
					case FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL;
					case ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
				});
			});
		}, (item, holder) -> holder.bind(item), new ArrayList<>(items.keySet()), true);

		var concatAdapter = new ConcatAdapter(new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.build(), headerAdapter, itemsAdapter);

		recycler.setAdapter(concatAdapter);
		sheet.setContentView(recycler);
		sheet.getBehavior().setPeekHeight(9999);
		sheet.show();

		DialogUtils.fixDialog(dialog.get());
	}

	public void openSettingsDialog() {
		final var dialog = new AtomicReference<Dialog>();

		var recycler = new RecyclerView(activity);
		recycler.setVerticalScrollBarEnabled(false);
		recycler.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.VERTICAL, false));

		var sheet = new BottomSheetDialog(activity);
		dialog.set(sheet);

		var headerAdapter = SingleViewAdapter.fromBindingDynamic(parent -> {
			var inflater = activity.getLayoutInflater();
			var binding = PopupSimpleHeaderBinding.inflate(inflater, parent, false);
			binding.text.setVisibility(View.GONE);
			binding.divider.setVisibility(View.INVISIBLE);
			return binding;
		});

		enum Action { QUALITY, BOOST, ASPECT }

		var items = new LinkedHashMap<PopupItem, Action>() {{
			put(new PopupItem(R.string.video_quality, R.drawable.ic_round_high_quality_24), Action.QUALITY);
			put(new PopupItem().setTitle("Audio boost: " + activity.getBoostLabel()).setIcon(R.drawable.ic_audio_boost), Action.BOOST);
			put(new PopupItem(R.string.aspect_ratio, R.drawable.ic_fullscreen), Action.ASPECT);
		}};

		var itemsAdapter = new SimpleAdapter<>(parent -> {
			var binding = PopupSimpleItemBinding.inflate(
					activity.getLayoutInflater(), parent, false);

			return new PopupItemHolder(binding, item -> {
				var action = items.get(item);

				if(action == null) {
					throw new NullPointerException("Action was null");
				}

				switch(action) {
					case QUALITY -> openResolutionDialog();
					case BOOST -> openBoostDialog();
					case ASPECT -> openScaleSettingsDialog();
				}

				dialog.get().dismiss();
			});
		}, (item, holder) -> holder.bind(item), new ArrayList<>(items.keySet()), true);

		var concatAdapter = new ConcatAdapter(new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.build(), headerAdapter, itemsAdapter);

		recycler.setAdapter(concatAdapter);
		sheet.setContentView(recycler);
		sheet.getBehavior().setPeekHeight(9999);
		sheet.show();

		DialogUtils.fixDialog(dialog.get());
	}

	public void openSubtitlesDialog() {
		var subtitles = activity.video.getSubtitles();
		if(subtitles == null) return;

		var items = new LinkedHashMap<PopupItem, CatalogSubtitle>();
		items.put(new PopupItem(R.string.none), null);

		for(var subtitle : subtitles) {
			items.put(new PopupItem().setTitle(subtitle.getTitle()), subtitle);
		}

		final var dialog = new AtomicReference<Dialog>();
		final var didSelectedVideo = new AtomicBoolean();

		var recycler = new RecyclerView(activity);
		recycler.setVerticalScrollBarEnabled(false);
		recycler.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.VERTICAL, false));

		var sheet = new BottomSheetDialog(activity);
		dialog.set(sheet);

		var headerAdapter = SingleViewAdapter.fromBindingDynamic(parent -> {
			var inflater = activity.getLayoutInflater();
			var binding = PopupSimpleHeaderBinding.inflate(inflater, parent, false);
			binding.text.setText("Select subtitles");
			return binding;
		});

		var itemsAdapter = new SimpleAdapter<>(parent -> {
			var binding = PopupSimpleItemBinding.inflate(
					activity.getLayoutInflater(), parent, false);

			return new PopupItemHolder(binding, item -> {
				var subtitle = items.get(item);
				activity.selectSubtitles(subtitle);
				activity.rememberCaptionChoice(subtitle);
				didSelectedVideo.set(true);
				dialog.get().dismiss();
			});
		}, (item, holder) -> holder.bind(item), new ArrayList<>(items.keySet()), true);

		var concatAdapter = new ConcatAdapter(new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.build(), headerAdapter, itemsAdapter);

		recycler.setAdapter(concatAdapter);
		sheet.setContentView(recycler);
		sheet.getBehavior().setPeekHeight(9999);
		sheet.show();

		DialogUtils.fixDialog(dialog.get());
	}

	/**
	 * A simple one-tap list. {@code onPick} receives the index of the tapped label.
	 */
	private void openChoiceDialog(String header, @NonNull List<String> labels, @NonNull java.util.function.IntConsumer onPick, @Nullable String footer) {
		final var dialog = new AtomicReference<Dialog>();
		var items = new LinkedHashMap<PopupItem, Integer>();

		for(int i = 0; i < labels.size(); i++) {
			items.put(new PopupItem().setTitle(labels.get(i)), i);
		}

		var recycler = new RecyclerView(activity);
		recycler.setVerticalScrollBarEnabled(false);
		recycler.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.VERTICAL, false));

		var sheet = new BottomSheetDialog(activity);
		dialog.set(sheet);

		var headerAdapter = SingleViewAdapter.fromBindingDynamic(parent -> {
			var binding = PopupSimpleHeaderBinding.inflate(activity.getLayoutInflater(), parent, false);
			binding.text.setText(header);
			return binding;
		});

		var itemsAdapter = new SimpleAdapter<>(parent -> {
			var binding = PopupSimpleItemBinding.inflate(activity.getLayoutInflater(), parent, false);

			return new PopupItemHolder(binding, item -> {
				var index = items.get(item);
				dialog.get().dismiss();
				if(index != null) onPick.accept(index);
			});
		}, (item, holder) -> holder.bind(item), new ArrayList<>(items.keySet()), true);

		var concatAdapter = new ConcatAdapter(new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.build(), headerAdapter, itemsAdapter);

		recycler.setAdapter(concatAdapter);
		sheet.setContentView(recycler);
		sheet.getBehavior().setPeekHeight(9999);
		sheet.show();

		DialogUtils.fixDialog(dialog.get());
	}

	/** Resolutions: "Auto" plus every height that the current stream or any other source offers. */
	public void openResolutionDialog() {
		var heights = activity.getAvailableHeights();
		var labels = new ArrayList<String>();
		var values = new ArrayList<Integer>();

		labels.add("Auto (best available)");
		values.add(0);

		for(var height : heights) {
			labels.add(height + "p" + (height >= 2160 ? " (4K)" : height >= 1440 ? " (2K)" : height >= 1080 ? " (Full HD)" : height >= 720 ? " (HD)" : ""));
			values.add(height);
		}

		openChoiceDialog("Video quality", labels, index -> activity.selectResolution(values.get(index)),
				null);
	}

	public void openBoostDialog() {
		var labels = List.of("Off", "+10 dB", "+20 dB");
		var values = List.of(0, 10, 20);

		openChoiceDialog("Audio boost", labels, index -> activity.setBoost(values.get(index)),
				"Makes quiet dialogue louder. Loud scenes may distort at +20 dB.");
	}

	public void openQualityDialog(boolean isRequired) {
		var videos = activity.episode.getVideos();
		if(videos == null) return;

		var items = new LinkedHashMap<PopupItem, CatalogVideo>();

		// Audio shortcuts first: the best server of each audio, remembered as the viewer's choice
		CatalogVideo bestSub = null, bestDub = null;

		for(var video : videos) {
			if(PlayerActivity.isDubTitle(video.getTitle())) {
				if(bestDub == null) bestDub = video;
			} else if(bestSub == null) bestSub = video;
		}

		if(bestSub != null) items.put(new PopupItem().setTitle("Japanese audio \u2022 English subtitles (best)"), bestSub);
		if(bestDub != null) items.put(new PopupItem().setTitle("English audio \u2022 Dub (best)"), bestDub);

		for(var video : videos) {
			items.put(new PopupItem().setTitle(video.getTitle()), video);
		}

		final var dialog = new AtomicReference<Dialog>();
		final var didSelectedVideo = new AtomicBoolean();

		var recycler = new RecyclerView(activity);
		recycler.setVerticalScrollBarEnabled(false);
		recycler.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.VERTICAL, false));

		var sheet = new BottomSheetDialog(activity);
		dialog.set(sheet);

		var headerAdapter = SingleViewAdapter.fromBindingDynamic(parent -> {
			var inflater = activity.getLayoutInflater();
			return PopupSimpleHeaderBinding.inflate(inflater, parent, false);
		});

		var itemsAdapter = new SimpleAdapter<>(parent -> {
			var binding = PopupSimpleItemBinding.inflate(
					activity.getLayoutInflater(), parent, false);

			return new PopupItemHolder(binding, item -> {
				var video = Objects.requireNonNull(items.get(item));
				activity.setAudioPreference(PlayerActivity.isDubTitle(video.getTitle()) ? "dub" : "sub");
				activity.playVideo(video);
				didSelectedVideo.set(true);
				dialog.get().dismiss();
			});
		}, (item, holder) -> holder.bind(item), new ArrayList<>(items.keySet()), true);

		if(isRequired) {
			sheet.setOnDismissListener(_dialog -> {
				if(didSelectedVideo.get()) {
					return;
				}

				activity.finish();
			});
		}

		var concatAdapter = new ConcatAdapter(new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.build(), headerAdapter, itemsAdapter);

		recycler.setAdapter(concatAdapter);
		sheet.setContentView(recycler);
		sheet.getBehavior().setPeekHeight(9999);
		sheet.show();

		DialogUtils.fixDialog(dialog.get());
	}

	public class PopupItem {
		private String title;
		private int id, icon;

		public PopupItem(@StringRes int title, @DrawableRes int icon) {
			this.title = activity.getString(title);
			this.icon = icon;
		}

		public PopupItem(@StringRes int title) {
			this.title = activity.getString(title);
		}

		public PopupItem() {}

		public PopupItem setTitle(String title) {
			this.title = title;
			return this;
		}

		public String getTitle() {
			return title;
		}

		public PopupItem setId(int id) {
			this.id = id;
			return this;
		}

		public int getId() {
			return id;
		}

		public PopupItem setIcon(@DrawableRes int icon) {
			this.icon = icon;
			return this;
		}

		@DrawableRes
		public int getIcon() {
			return icon;
		}
	}

	private static class PopupItemHolder extends RecyclerView.ViewHolder {
		private final PopupSimpleItemBinding binding;
		private PopupItem item;

		public PopupItemHolder(@NonNull PopupSimpleItemBinding binding, ItemSelectListener selectCallback) {
			super(binding.getRoot());
			this.binding = binding;

			binding.getRoot().setOnClickListener(v ->
					selectCallback.onItemSelected(item));
		}

		public void bind(@NonNull PopupItem item) {
			if(item.icon == 0) {
				binding.icon.setVisibility(View.GONE);
			} else {
				binding.icon.setVisibility(View.VISIBLE);
				binding.icon.setImageResource(item.icon);
			}

			this.item = item;
			binding.text.setText(item.title);
		}
	}

	private interface ItemSelectListener {
		void onItemSelected(@NonNull PopupItem item);
	}
}