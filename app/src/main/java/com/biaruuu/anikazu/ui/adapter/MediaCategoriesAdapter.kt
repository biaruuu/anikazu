package com.biaruuu.anikazu.ui.adapter

import android.annotation.SuppressLint
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.biaruuu.anikazu.R
import com.biaruuu.anikazu.databinding.ItemListMediaCategoryBinding
import com.biaruuu.anikazu.extensions.data.CatalogMedia
import com.biaruuu.anikazu.util.ui.ViewUtil

/** The rows on Home and in the Library: a title with a row of anime cards under it. */
class MediaCategoriesAdapter : RecyclerView.Adapter<MediaCategoriesAdapter.ViewHolder>() {
	private var categories: List<Category> = ArrayList()

	init {
		setHasStableIds(true)
	}

	override fun getItemId(position: Int) = categories[position].id

	@SuppressLint("NotifyDataSetChanged")
	fun setCategories(categories: List<Category>) {
		this.categories = categories
		notifyDataSetChanged()
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val binding = ItemListMediaCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
		val viewHolder = ViewHolder(binding)
		val adapter = MediaCatalogAdapter()
		val side = parent.resources.getDimensionPixelSize(R.dimen.row_side_padding)

		binding.mediaCatalogCategoryItems.setRecycledViewPool(itemsPool)
		binding.mediaCatalogCategoryItems.setHasFixedSize(true)
		binding.mediaCatalogCategoryItems.adapter = adapter

		// Rows line up with the screen edge, also in landscape with a cut-out or navigation bar on the side
		ViewUtil.setOnApplyUiInsetsListener(binding.mediaCatalogCategoryTitle, { insets ->
			ViewUtil.setHorizontalPadding(binding.mediaCatalogCategoryTitle, insets.left + side)
		}, parent.rootWindowInsets)

		ViewUtil.setOnApplyUiInsetsListener(binding.mediaCatalogCategoryItems, { insets ->
			ViewUtil.setHorizontalPadding(binding.mediaCatalogCategoryItems, insets.left + side)
		}, parent.rootWindowInsets)

		viewHolder.setAdapter(adapter)
		return viewHolder
	}

	override fun onViewRecycled(holder: ViewHolder) = holder.unbind()

	override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(categories[position])

	override fun getItemCount() = categories.size

	class ViewHolder(private val binding: ItemListMediaCategoryBinding) : RecyclerView.ViewHolder(binding.root) {
		private var adapter: MediaCatalogAdapter? = null
		var category: Category? = null
			private set

		fun setAdapter(adapter: MediaCatalogAdapter) {
			this.adapter = adapter
		}

		fun bind(category: Category) {
			val count = category.getItems()?.size ?: 0

			if(category.showCount && count > 0) {
				val text = SpannableString("${category.title}   $count")
				val start = category.title.length + 3
				text.setSpan(ForegroundColorSpan(0x99FFFFFF.toInt()), start, text.length, 0)
				text.setSpan(RelativeSizeSpan(.8f), start, text.length, 0)
				binding.mediaCatalogCategoryTitle.text = text
			} else {
				binding.mediaCatalogCategoryTitle.text = category.title
			}

			adapter?.setItems(category.getItems())

			this.category = category
			category.setAssociatedViewHolder(this)
		}

		fun unbind() {
			adapter?.setItems(null)
			category?.setAssociatedViewHolder(null)
		}
	}

	class Category @JvmOverloads constructor(
		@JvmField val title: String,
		items: Collection<CatalogMedia>? = null
	) {
		@JvmField var id: Long = 0
		@JvmField var showCount: Boolean = false
		private var list: List<CatalogMedia>? = null
		private var holderRef: ViewHolder? = null

		init {
			setItems(items)
		}

		fun getItems(): List<CatalogMedia>? = list

		fun setItems(items: Collection<CatalogMedia>?) {
			if(items is List<CatalogMedia>) list = items
			else if(items != null) list = ArrayList(items)

			holderRef?.let {
				if(list == null) list = ArrayList()
				it.bind(this)
			}
		}

		fun setAssociatedViewHolder(holder: ViewHolder?) {
			holderRef = holder
		}
	}

	private companion object {
		val itemsPool = RecyclerView.RecycledViewPool()
	}
}
