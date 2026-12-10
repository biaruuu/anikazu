package com.biaruuu.anikazu.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.biaruuu.anikazu.R
import com.biaruuu.anikazu.extensions.data.CatalogMedia
import com.biaruuu.anikazu.extensions.support.anivexa.SeasonsApi
import com.biaruuu.anikazu.util.MediaExtras
import com.bumptech.glide.Glide
import java.util.function.Consumer

/** The "More Like This" grid on the details page. Poster height follows the real column width, so it works on any screen. */
class SimilarGridAdapter(
	private val fragment: Fragment,
	private val items: List<SeasonsApi.Season>,
	private val columns: Int,
	private val onOpen: Consumer<SeasonsApi.Season>
) : RecyclerView.Adapter<SimilarGridAdapter.Holder>() {

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
		val root = LayoutInflater.from(parent.context).inflate(R.layout.item_similar, parent, false)
		root.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
		return Holder(root)
	}

	override fun getItemCount() = items.size

	override fun onBindViewHolder(holder: Holder, position: Int) {
		val item = items[position]
		val root = holder.itemView
		val density = root.resources.displayMetrics.density

		// 2:3 poster, from the screen width, the columns and the item padding
		val screen = root.resources.displayMetrics.widthPixels
		val width = (screen - 20 * density) / columns - 12 * density
		holder.poster.layoutParams.height = (width * 1.5f).toInt()

		holder.name.text = item.title()
		holder.audio.text = ""
		holder.scrim.visibility = View.GONE
		holder.logo.visibility = View.GONE
		holder.titleArt.visibility = View.GONE
		root.tag = item

		Glide.with(holder.poster).load(item.cover()).into(holder.poster)

		// Title artwork and "Dub | Sub" like on the home cards
		val lookup = CatalogMedia("ANILIST;;;ANILIST;;;" + item.id())
		lookup.titles.add(item.title())
		lookup.setId("anilist", item.id().toString())

		MediaExtras.load(root.context, lookup) { extras ->
			if(root.tag !== item || !fragment.isAdded) return@load

			holder.audio.text = extras.audio() ?: "Subtitled"

			// The title is written under the card, so no artwork means a clean poster
			val logo = extras.logo()
			if(logo != null) {
				holder.scrim.visibility = View.VISIBLE
				holder.logo.visibility = View.VISIBLE
				Glide.with(holder.logo).load(logo).override(400, 160).into(holder.logo)
			}
		}

		root.setOnClickListener { onOpen.accept(item) }
	}

	class Holder(view: View) : RecyclerView.ViewHolder(view) {
		val poster: ImageView = view.findViewById(R.id.similar_poster)
		val name: TextView = view.findViewById(R.id.similar_name)
		val audio: TextView = view.findViewById(R.id.similar_audio)
		val scrim: View = view.findViewById(R.id.similar_scrim)
		val logo: ImageView = view.findViewById(R.id.similar_logo)
		val titleArt: TextView = view.findViewById(R.id.similar_title_art)
	}
}
