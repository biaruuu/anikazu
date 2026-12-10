package com.biaruuu.anikazu.ui.adapter;

import static com.biaruuu.anikazu.util.ui.ViewUtil.dpPx;

import android.annotation.SuppressLint;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.biaruuu.anikazu.databinding.GridMediaCatalogBinding;
import com.biaruuu.anikazu.extensions.data.CatalogMedia;
import com.biaruuu.anikazu.sdk.util.UniqueIdGenerator;
import com.biaruuu.anikazu.util.MediaUtils;
import com.biaruuu.anikazu.util.ui.ViewUtil;

import java.util.List;
import java.util.WeakHashMap;

public class MediaCatalogAdapter extends RecyclerView.Adapter<MediaCatalogAdapter.ViewHolder> {
	private static final String TAG = "MediaCatalogAdapter";
	private final WeakHashMap<CatalogMedia, Long> ids = new WeakHashMap<>();
	private final UniqueIdGenerator idGenerator = new UniqueIdGenerator();
	private List<? extends CatalogMedia> items;

	public MediaCatalogAdapter(List<CatalogMedia> items) {
		setHasStableIds(true);
		this.items = items;
		com.biaruuu.anikazu.util.MediaExtras.prefetch(items);

		if(items != null) {
			for(var item : items) {
				ids.put(item, idGenerator.getLong());
			}
		}
	}

	public MediaCatalogAdapter() {
		this(null);
	}

	@Override
	public long getItemId(int position) {
		var id = ids.get(items.get(position));

		if(id == null) {
			throw new IllegalStateException("No id found for item at position " + position);
		}

		return id;
	}

	@SuppressLint("NotifyDataSetChanged")
	public void setItems(List<? extends CatalogMedia> items) {
		idGenerator.clear();

		if(items == null) {
			this.items = null;
			return;
		} else {
			for(var item : items) {
				ids.put(item, idGenerator.getLong());
			}
		}

		this.items = items;
		com.biaruuu.anikazu.util.MediaExtras.prefetch(items);

		notifyDataSetChanged();
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		var inflater = LayoutInflater.from(parent.getContext());
		var binding = GridMediaCatalogBinding.inflate(inflater, parent, false);

		// Crunchyroll sized cards
		binding.getRoot().getLayoutParams().width = dpPx(150);

		if(!ViewUtil.setRightMargin(binding.getRoot(), dpPx(12))) {
			throw new IllegalStateException("Failed to set right margin!");
		}

		var viewHolder = new ViewHolder(binding);

		binding.getRoot().setOnClickListener(view ->
				MediaUtils.launchMediaActivity(parent.getContext(), viewHolder.getItem()));

		binding.getRoot().setOnLongClickListener(view -> {
			var media = viewHolder.getItem();
			var index = items.indexOf(media);

			MediaUtils.openMediaActionsMenu(parent.getContext(), media, () -> MediaUtils.isMediaFiltered(media, isFiltered -> {
				if(!isFiltered) return;

				items.remove(media);
				notifyItemRemoved(index);
			}));
			return true;
		});

		return viewHolder;
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		holder.bind(items.get(position));
	}

	@Override
	public int getItemCount() {
		if(items == null) {
			return 0;
		}

		return items.size();
	}

	public static class ViewHolder extends RecyclerView.ViewHolder {
		private final GridMediaCatalogBinding binding;
		private CatalogMedia item;

		public ViewHolder(@NonNull GridMediaCatalogBinding binding) {
			super(binding.getRoot());
			this.binding = binding;
		}

		public CatalogMedia getItem() {
			return item;
		}

		public void bind(@NonNull CatalogMedia item) {
			this.item = item;

			binding.title.setText(item.getTitle());
			binding.ongoing.setVisibility(View.GONE);

			binding.scoreWrapper.setVisibility(View.GONE);
			binding.cardLogo.setVisibility(View.GONE);
			binding.cardTitleArt.setVisibility(View.GONE);
			binding.logoScrim.setVisibility(View.GONE);
			binding.ribbon.setVisibility(View.GONE);
			binding.audio.setText("");

			binding.more.setVisibility(View.VISIBLE);
			binding.more.setOnClickListener(v ->
					MediaUtils.openMediaActionsMenu(v.getContext(), item, () -> {}));

			try {
				Glide.with(binding.getRoot())
						.load(item.poster.extraLarge != null ? item.poster.extraLarge
								: item.poster.large != null ? item.poster.large : item.poster.medium)
						.into(binding.mediaItemBanner);
			} catch(IllegalArgumentException e) {
				Log.e(TAG, "Failed to load a poster", e);
			}

			// The title artwork on the poster and "Dub | Sub" underneath, like Crunchyroll
			com.biaruuu.anikazu.util.MediaExtras.load(binding.getRoot().getContext(), item, extras -> {
				if(item != ViewHolder.this.item) return;

				binding.audio.setText(extras.audio() == null ? "" : extras.audio());

				// The title is already written under the card, so without TMDB artwork the poster stays clean
				binding.cardTitleArt.setVisibility(View.GONE);

				if(extras.logo() == null) {
					binding.cardLogo.setVisibility(View.GONE);
					binding.logoScrim.setVisibility(View.GONE);
				} else {
					binding.logoScrim.setVisibility(View.VISIBLE);
					binding.cardLogo.setVisibility(View.VISIBLE);

					try {
						Glide.with(binding.cardLogo).load(extras.logo()).override(400, 160).into(binding.cardLogo);
					} catch(IllegalArgumentException e) {
						Log.e(TAG, "Failed to load a title logo", e);
					}
				}
			});

			// A ribbon on posters that are in one of your lists
			new Thread(() -> {
				var saved = com.biaruuu.anikazu.app.AweryApp.getDatabase().getMediaProgressDao().get(item.globalId);
				if(saved == null || saved.getListsCount() <= 0) return;

				binding.getRoot().post(() -> {
					if(item == ViewHolder.this.item) binding.ribbon.setVisibility(View.VISIBLE);
				});
			}, "card-ribbon").start();
		}
	}
}