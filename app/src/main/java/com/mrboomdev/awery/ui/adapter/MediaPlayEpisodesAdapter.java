package com.mrboomdev.awery.ui.adapter;

import static com.mrboomdev.awery.app.AweryApp.getDatabase;
import static com.mrboomdev.awery.app.AweryLifecycle.getActivity;
import static com.mrboomdev.awery.app.AweryLifecycle.getContext;
import static com.mrboomdev.awery.app.AweryLifecycle.runOnUiThread;
import static com.mrboomdev.awery.util.NiceUtils.stream;
import static com.mrboomdev.awery.util.ui.ViewUtil.dpPx;
import static com.mrboomdev.awery.util.ui.ViewUtil.setTopMargin;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.theme.overlay.MaterialThemeOverlay;
import com.mrboomdev.awery.databinding.ItemListEpisodeBinding;
import com.mrboomdev.awery.extensions.data.CatalogEpisode;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.data.CatalogMediaProgress;
import com.mrboomdev.awery.sdk.util.UniqueIdGenerator;
import com.mrboomdev.awery.ui.activity.MediaActivity;
import com.mrboomdev.awery.ui.fragments.MediaPlayFragment;
import com.mrboomdev.awery.util.MediaUtils;
import com.mrboomdev.awery.util.exceptions.UnimplementedException;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.WeakHashMap;

public class MediaPlayEpisodesAdapter extends RecyclerView.Adapter<MediaPlayEpisodesAdapter.ViewHolder> {
	private final WeakHashMap<CatalogEpisode, Long> progresses = new WeakHashMap<>();
	private final WeakHashMap<CatalogEpisode, Long> ids = new WeakHashMap<>();
	private final UniqueIdGenerator idGenerator = new UniqueIdGenerator();
	private OnEpisodeSelectedListener onEpisodeSelectedListener;
	private ArrayList<CatalogEpisode> items = new ArrayList<>();
	private CatalogMedia media;
	private boolean ascending = true;

	/** Takes effect on the next setItems call. */
	public void setAscending(boolean ascending) {
		this.ascending = ascending;
	}

	public MediaPlayEpisodesAdapter() {
		setHasStableIds(true);
	}

	@SuppressLint("NotifyDataSetChanged")
	public void setItems(CatalogMedia media, Collection<? extends CatalogEpisode> items) {
		this.media = media;
		idGenerator.clear();

		if(media == null || items == null) {
			this.items = null;
			progresses.clear();
			ids.clear();
			notifyDataSetChanged();
			return;
		}

		for(var item : items) {
			ids.put(item, idGenerator.getLong());
		}

		this.items = new ArrayList<>(items);
		this.items.sort(ascending
				? java.util.Comparator.comparingDouble(CatalogEpisode::getNumber)
				: java.util.Comparator.comparingDouble(CatalogEpisode::getNumber).reversed());

		// Tell RecyclerView right away, otherwise it lays out against the old count
		notifyDataSetChanged();

		new Thread(() -> {
			var progressDao = getDatabase().getMediaProgressDao();
			var progress = progressDao.get(media.globalId);

			if(progress != null) {
				for(var entry : progress.progresses.entrySet()) {
					stream(items)
							.filter(e -> e.getNumber() == entry.getKey())
							.findFirst().ifPresent(episode ->
									progresses.put(episode, entry.getValue()));
				}
			}

			runOnUiThread(this::notifyDataSetChanged);
		}).start();
	}

	@Override
	public int getItemViewType(int position) {
		return MediaPlayFragment.VIEW_TYPE_EPISODE;
	}

	public void setOnEpisodeSelectedListener(OnEpisodeSelectedListener listener) {
		this.onEpisodeSelectedListener = listener;
	}

	public interface OnEpisodeSelectedListener {
		void onEpisodeSelected(@NonNull CatalogEpisode episode, ArrayList<CatalogEpisode> episodes);
	}

	@Override
	public long getItemId(int position) {
		if(items == null || position < 0 || position >= items.size()) return RecyclerView.NO_ID;

		var id = ids.get(items.get(position));
		return id == null ? RecyclerView.NO_ID : id;
	}

	private void changeWatchedState(
			CatalogEpisode episode,
			long episodeProgress,
			@NonNull ViewHolder holder,
			Runnable callback
	) {
		progresses.put(episode, episodeProgress);
		holder.updateProgress();

		new Thread(() -> {
			var progressDao = getDatabase().getMediaProgressDao();

			var progress = progressDao.get(media.globalId);
			if(progress == null) progress = new CatalogMediaProgress(media.globalId);

			progress.progresses.put(episode.getNumber(), episodeProgress);
			progressDao.insert(progress);

			if(callback != null) {
				callback.run();
			}
		}).start();
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		var inflater = LayoutInflater.from(parent.getContext());
		var binding = ItemListEpisodeBinding.inflate(inflater, parent, false);
		var holder = new ViewHolder(binding);

		binding.download.setOnClickListener(v ->
				com.mrboomdev.awery.util.Toasts.info(v.getContext(), "Download is coming soon"));

		binding.options.setOnClickListener(v -> {
			long progress = Objects.requireNonNullElse(
					progresses.get(holder.getItem()), 0L);

			var menu = new PopupMenu(MaterialThemeOverlay.wrap(v.getContext(), null,
					0, com.google.android.material.R.style.Widget_Material3_PopupMenu), v);

			menu.getMenu().add(0, 0, 0, progress != 0
					? "Remove from Watched" : "Mark as Watched");
			menu.getMenu().add(0, 3, 1, "Share");

//			menu.getMenu().add(0, 2, 0, "Download");
//			menu.getMenu().add(0, 4, 0, "Hide");

			menu.setOnMenuItemClickListener(item -> switch(item.getItemId()) {
				case 0 -> {
					changeWatchedState(holder.getItem(), progress != 0 ? 0 : -1L, holder, null);
					yield true;
				}

				case 1 -> {
					var activity = (MediaActivity) getActivity(getContext(parent));
					var episode = holder.getItem();

					if(activity == null) {
						throw new NullPointerException("No activity was found with type of MediaActivity");
					}

					activity.launchAction(MediaUtils.ACTION_COMMENTS, episode);
					yield true;
				}

				case 2 -> throw new UnimplementedException("Download not implemented");
				case 3 -> {
					if(media != null) MediaUtils.shareMedia(v.getContext(), media);
					yield true;
				}
				case 4 -> throw new UnimplementedException("Hide not implemented");
				default -> throw new IllegalStateException("Unexpected value: " + item.getItemId());
			});

			menu.show();
		});

		binding.container.setOnClickListener(v -> {
			var item = holder.getItem();
			if(onEpisodeSelectedListener == null) return;

			changeWatchedState(holder.getItem(), -1, holder, () ->
					runOnUiThread(() -> onEpisodeSelectedListener.onEpisodeSelected(item, items)));
		});

		return holder;
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		holder.bind(items.get(position));
	}

	@Override
	public int getItemCount() {
		if(items == null) return 0;
		return items.size();
	}

	public class ViewHolder extends RecyclerView.ViewHolder {
		private final ItemListEpisodeBinding binding;
		private CatalogEpisode item;

		public ViewHolder(@NonNull ItemListEpisodeBinding binding) {
			super(binding.getRoot());
			this.binding = binding;
		}

		public CatalogEpisode getItem() {
			return item;
		}

		public void updateProgress() {
			long progress = Objects.requireNonNullElse(progresses.get(item), 0L);
			var watched = progress != 0;

			// Like Crunchyroll: the thumbnail is dimmed, a replay icon sits on it and "Watched" replaces the length
			binding.badgeWatched.setVisibility(watched ? View.VISIBLE : View.GONE);
			binding.badgeReplay.setVisibility(watched ? View.VISIBLE : View.GONE);
			binding.banner.setAlpha(watched ? .4f : 1f);
			binding.bannerWrapper.setAlpha(1f);
			binding.badgeDuration.setVisibility(watched || binding.badgeDuration.getText().length() == 0 ? View.GONE : View.VISIBLE);
		}

		@SuppressLint("SetTextI18n")
		public void bind(@NonNull CatalogEpisode item) {
			this.item = item;

			// "1. A Single Man and a Little Girl Meet"
			var name = item.getTitle() == null ? "" : item.getTitle().trim();
			var number = String.valueOf((int) item.getNumber());
			binding.title.setText(name.matches("^\\d+[.:)\\s-].*") ? name : number + ". " + (name.isEmpty() ? "Episode " + number : name));
			binding.badgeNumber.setText("E" + number);
			updateProgress();

			// The length goes on the thumbnail, the date stays under the title
			var duration = item.getMeta() != null ? item.getMeta().trim() : "";
			binding.badgeDuration.setText(duration);
			binding.badgeDuration.setVisibility(duration.isEmpty() ? View.GONE : View.VISIBLE);
			updateProgress();

			var meta = new StringBuilder();

			if(item.getReleaseDate() > 0) {
				var calendar = Calendar.getInstance();
				calendar.setTimeInMillis(item.getReleaseDate());

				if(meta.length() > 0) meta.append(" · ");
				meta.append(String.format(java.util.Locale.US, "%04d.%02d.%02d",
						calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DATE)));
			}

			// The date and synopsis live on the player page, the row is thumbnail, title and two buttons
			binding.meta.setVisibility(View.GONE);
			binding.description.setVisibility(View.GONE);

			// No thumbnail of its own? Use the show's artwork so the rows stay aligned
			var image = item.getBanner();
			if(image == null && media != null) image = media.getBestBanner();

			binding.bannerWrapper.setVisibility(View.VISIBLE);
			binding.banner.setImageDrawable(null);

			if(image != null) {
				Glide.with(binding.banner)
						.load(image)
						.into(binding.banner);
			} else {
				Glide.with(binding.banner).clear(binding.banner);
			}
		}
	}
}