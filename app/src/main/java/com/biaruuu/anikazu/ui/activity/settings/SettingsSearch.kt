package com.biaruuu.anikazu.ui.activity.settings

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.biaruuu.anikazu.R
import com.biaruuu.anikazu.data.settings.SettingsItem
import java.util.function.Consumer

/** Finds settings by name or description in the whole settings tree. */
object SettingsSearch {
	/** [screen] is the screen to open: the item itself if it is a screen, otherwise the screen it lives in. */
	class Hit(val title: String, val path: String, val screen: SettingsItem)

	@JvmStatic
	fun find(context: Context, root: SettingsItem, query: String): List<Hit> {
		val needle = query.trim().lowercase()
		if(needle.isEmpty()) return emptyList()

		val hits = ArrayList<Hit>()
		walk(context, root, "", needle, hits)
		return hits
	}

	private fun walk(context: Context, node: SettingsItem, trail: String, needle: String, out: MutableList<Hit>) {
		val children = node.items ?: return

		for(child in children) {
			if(!child.isVisible) continue

			val title = child.getTitle(context) ?: continue
			val description = child.getDescription(context) ?: ""

			val childItems = child.items
			if(title.lowercase().contains(needle) || description.lowercase().contains(needle)) {
				val path = if(trail.isEmpty()) description else trail
				out.add(Hit(title, path.ifEmpty { title }, if(childItems != null) child else node))
			}

			if(childItems != null) {
				walk(context, child, if(trail.isEmpty()) title else "$trail › $title", needle, out)
			}
		}
	}
}

/** The search box that sits under the header. It stays put while the list below swaps between settings and results. */
class SettingsSearchBarAdapter(private val onQuery: Consumer<String>) : RecyclerView.Adapter<SettingsSearchBarAdapter.Holder>() {
	init {
		setHasStableIds(true)
	}

	override fun getItemId(position: Int) = 1L
	override fun getItemCount() = 1

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
		val view = LayoutInflater.from(parent.context).inflate(R.layout.layout_settings_search, parent, false)
		val input = view.findViewById<EditText>(R.id.settings_search_input)
		val clear = view.findViewById<View>(R.id.settings_search_clear)

		input.addTextChangedListener(object : TextWatcher {
			override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
			override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

			override fun afterTextChanged(s: Editable?) {
				val text = s?.toString() ?: ""
				clear.visibility = if(text.isEmpty()) View.GONE else View.VISIBLE
				onQuery.accept(text)
			}
		})

		input.setOnEditorActionListener { v, actionId, _ ->
			if(actionId == EditorInfo.IME_ACTION_SEARCH) {
				v.clearFocus()
				true
			} else false
		}

		clear.setOnClickListener { input.setText("") }
		return Holder(view)
	}

	override fun onBindViewHolder(holder: Holder, position: Int) {}

	class Holder(view: View) : RecyclerView.ViewHolder(view)
}

/** The list of matches. A tap opens the screen the setting lives in. */
class SettingsSearchResultsAdapter(private val onOpen: Consumer<SettingsSearch.Hit>) :
	RecyclerView.Adapter<SettingsSearchResultsAdapter.Holder>() {
	private var hits: List<SettingsSearch.Hit> = emptyList()

	init {
		setHasStableIds(true)
	}

	fun setHits(hits: List<SettingsSearch.Hit>) {
		this.hits = hits
		@Suppress("NotifyDataSetChanged")
		notifyDataSetChanged()
	}

	// One extra row says "No settings found" when nothing matches
	override fun getItemCount() = if(hits.isEmpty()) 1 else hits.size
	override fun getItemId(position: Int) = if(hits.isEmpty()) -1L else position.toLong() + 1000

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
		LayoutInflater.from(parent.context).inflate(R.layout.item_settings_search_result, parent, false)
	)

	override fun onBindViewHolder(holder: Holder, position: Int) {
		if(hits.isEmpty()) {
			holder.title.text = "No settings found"
			holder.path.text = "Try another word"
			holder.itemView.setOnClickListener(null)
			holder.itemView.isClickable = false
			return
		}

		val hit = hits[position]
		holder.title.text = hit.title
		holder.path.text = hit.path
		holder.itemView.isClickable = true
		holder.itemView.setOnClickListener { onOpen.accept(hit) }
	}

	class Holder(view: View) : RecyclerView.ViewHolder(view) {
		val title: TextView = view.findViewById(R.id.result_title)
		val path: TextView = view.findViewById(R.id.result_path)
	}
}
