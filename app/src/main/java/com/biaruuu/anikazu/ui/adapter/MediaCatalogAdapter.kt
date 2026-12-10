package com.biaruuu.anikazu.ui.adapter

import android.annotation.SuppressLint
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.biaruuu.anikazu.R
import com.biaruuu.anikazu.app.AweryApp
import com.biaruuu.anikazu.databinding.GridMediaCatalogBinding
import com.biaruuu.anikazu.extensions.data.CatalogMedia
import com.biaruuu.anikazu.sdk.util.UniqueIdGenerator
import com.biaruuu.anikazu.util.MediaExtras
import com.biaruuu.anikazu.util.MediaUtils
import com.biaruuu.anikazu.util.ui.ViewUtil
import com.bumptech.glide.Glide
import java.util.WeakHashMap

/** The row of anime cards on Home, Search and the lists. The card width follows the screen size (see catalog_card_width). */
class MediaCatalogAdapter @JvmOverloads constructor(
	items: List<CatalogMedia>? = null
) : RecyclerView.Adapter<MediaCatalogAdapter.ViewHolder>() {
	private val ids = WeakHashMap<CatalogMedia, Long>()
	private val idGenerator = UniqueIdGenerator()
	private var items: List<CatalogMedia>? = items

	init {
		setHasStableIds(true)
		MediaExtras.prefetch(items)
		items?.forEach { ids[it] = idGenerator.long }
	}

	override fun getItemId(position: Int): Long {
		val item = items!![position]
		return ids[item] ?: throw IllegalStateException("No id found for item at position $position")
	}

	@SuppressLint("NotifyDataSetChanged")
	fun setItems(items: List<CatalogMedia>?) {
		idGenerator.clear()

		if(items == null) {
			this.items = null
			return
		}

		items.forEach { ids[it] = idGenerator.long }
		this.items = items
		MediaExtras.prefetch(items)
		notifyDataSetChanged()
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val binding = GridMediaCatalogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
		val root = binding.root

		// Size by screen: smaller on a small phone, bigger on a tablet
		root.layoutParams.width = parent.resources.getDimensionPixelSize(R.dimen.catalog_card_width)

		check(ViewUtil.setRightMargin(root, parent.resources.getDimensionPixelSize(R.dimen.catalog_card_gap))) {
			"Failed to set right margin!"
		}

		val holder = ViewHolder(binding)

		root.setOnClickListener { holder.item?.let { MediaUtils.launchMediaActivity(parent.context, it) } }

		root.setOnLongClickListener {
			val media = holder.item ?: return@setOnLongClickListener true
			val index = items?.indexOf(media) ?: -1

			MediaUtils.openMediaActionsMenu(parent.context, media) {
				MediaUtils.isMediaFiltered(media) { isFiltered ->
					if(!isFiltered) return@isMediaFiltered

					@Suppress("UNCHECKED_CAST")
					if((items as? MutableList<CatalogMedia>)?.remove(media) == true && index >= 0) {
						notifyItemRemoved(index)
					}
				}
			}

			true
		}

		return holder
	}

	override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(items!![position])

	override fun getItemCount() = items?.size ?: 0

	class ViewHolder(private val binding: GridMediaCatalogBinding) : RecyclerView.ViewHolder(binding.root) {
		var item: CatalogMedia? = null
			private set

		fun bind(item: CatalogMedia) {
			this.item = item

			with(binding) {
				title.text = item.title
				ongoing.visibility = View.GONE
				scoreWrapper.visibility = View.GONE
				cardLogo.visibility = View.GONE
				cardTitleArt.visibility = View.GONE
				logoScrim.visibility = View.GONE
				ribbon.visibility = View.GONE
				audio.text = ""

				more.visibility = View.VISIBLE
				more.setOnClickListener { MediaUtils.openMediaActionsMenu(it.context, item) {} }
			}

			val poster = item.poster
			try {
				Glide.with(binding.root)
					.load(poster.extraLarge ?: poster.large ?: poster.medium)
					.into(binding.mediaItemBanner)
			} catch(e: IllegalArgumentException) {
				Log.e(TAG, "Failed to load a poster", e)
			}

			// The title artwork on the poster and "Dub | Sub" underneath, like Crunchyroll
			MediaExtras.load(binding.root.context, item) { extras ->
				if(item !== this.item) return@load

				binding.audio.text = extras.audio() ?: ""

				// The title is already written under the card, so without TMDB artwork the poster stays clean
				binding.cardTitleArt.visibility = View.GONE

				val logo = extras.logo()
				if(logo == null) {
					binding.cardLogo.visibility = View.GONE
					binding.logoScrim.visibility = View.GONE
				} else {
					binding.logoScrim.visibility = View.VISIBLE
					binding.cardLogo.visibility = View.VISIBLE

					try {
						Glide.with(binding.cardLogo).load(logo).override(400, 160).into(binding.cardLogo)
					} catch(e: IllegalArgumentException) {
						Log.e(TAG, "Failed to load a title logo", e)
					}
				}
			}

			// A ribbon on posters that are in one of your lists
			Thread({
				val saved = AweryApp.getDatabase().mediaProgressDao.get(item.globalId)
				if(saved == null || saved.listsCount <= 0) return@Thread

				binding.root.post { if(item === this.item) binding.ribbon.visibility = View.VISIBLE }
			}, "card-ribbon").start()
		}
	}

	private companion object {
		const val TAG = "MediaCatalogAdapter"
	}
}
