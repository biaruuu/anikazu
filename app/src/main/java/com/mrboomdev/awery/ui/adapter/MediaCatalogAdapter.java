package com.mrboomdev.awery.ui.adapter;

import static com.mrboomdev.awery.util.ui.ViewUtil.dpPx;

import android.annotation.SuppressLint;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.mrboomdev.awery.databinding.GridMediaCatalogBinding;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.sdk.util.UniqueIdGenerator;
import com.mrboomdev.awery.util.MediaUtils;
import com.mrboomdev.awery.util.ui.ViewUtil;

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
		com.mrboomdev.awery.util.MediaExtras.prefetch(items);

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
		com.mrboomdev.awery.util.MediaExtras.prefetch(items);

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
						.load(item.poster.large)
						.into(binding.mediaItemBanner);
			} catch(IllegalArgumentException e) {
				Log.e(TAG, "Failed to load a poster", e);
			}

			// The title artwork on the poster and "Dub | Sub" underneath. Something shows at once, the real data replaces it
			binding.logoScrim.setVisibility(View.VISIBLE);

			var known = com.mrboomdev.awery.util.MediaExtras.quick(item);
			binding.audio.setText(known.audio());
			com.mrboomdev.awery.util.MediaExtras.bindLogo(binding.cardLogo, binding.cardTitleArt, item.getTitle(), known.logo());

			com.mrboomdev.awery.util.MediaExtras.load(binding.getRoot().getContext(), item, extras -> {
				if(item != ViewHolder.this.item) return;

				binding.audio.setText(extras.audio() == null ? "Subtitled" : extras.audio());
				binding.logoScrim.setVisibility(View.VISIBLE);

				// Every card gets title artwork: TMDB's logo, or the title set as bold text when there is none
				if(!java.util.Objects.equals(extras.logo(), known.logo()) || extras.logo() == null) {
					com.mrboomdev.awery.util.MediaExtras.bindLogo(binding.cardLogo, binding.cardTitleArt, item.getTitle(), extras.logo());
				}
			});

			// A ribbon on posters that are in one of your lists
			new Thread(() -> {
				var saved = com.mrboomdev.awery.app.AweryApp.getDatabase().getMediaProgressDao().get(item.globalId);
				if(saved == null || saved.getListsCount() <= 0) return;

				binding.getRoot().post(() -> {
					if(item == ViewHolder.this.item) binding.ribbon.setVisibility(View.VISIBLE);
				});
			}, "card-ribbon").start();
		}
	}
}