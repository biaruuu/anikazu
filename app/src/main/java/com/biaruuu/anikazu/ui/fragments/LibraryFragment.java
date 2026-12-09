package com.biaruuu.anikazu.ui.fragments;

import static com.biaruuu.anikazu.app.AweryLifecycle.runDelayed;
import static com.biaruuu.anikazu.app.AweryLifecycle.runOnUiThread;
import static com.biaruuu.anikazu.data.Constants.CATALOG_LIST_BLACKLIST;
import static com.biaruuu.anikazu.util.NiceUtils.stream;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.anikazu.app.AweryApp;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.data.db.DBCatalogMedia;
import com.biaruuu.anikazu.extensions.data.CatalogMediaProgress;
import com.biaruuu.anikazu.ui.adapter.MediaCategoriesAdapter;
import com.biaruuu.anikazu.sdk.util.UniqueIdGenerator;

import java.util.ArrayList;
import java.util.List;

public class LibraryFragment extends MediaCatalogListsFragment {
	private final MediaCategoriesAdapter categoriesAdapter = new MediaCategoriesAdapter();
	private final List<MediaCategoriesAdapter.Category> categories = new ArrayList<>();
	private final UniqueIdGenerator idGenerator = new UniqueIdGenerator();
	private final List<com.biaruuu.anikazu.ui.ShareCard.Section> shareSections = new ArrayList<>();
	private android.widget.TextView summaryView;
	private static LibraryFragment instance;
	private boolean didDataChanged;
	private long loadId;

	@Override
	public void onResume() {
		super.onResume();

		if(didDataChanged) {
			loadData();
			didDataChanged = false;
		}
	}

	@Override
	public void onDestroy() {
		super.onDestroy();
		instance = null;
	}

	@Override
	public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
		getConcatAdapter().addAdapter(getHeaderAdapter());
		getConcatAdapter().addAdapter(com.biaruuu.anikazu.util.ui.adapter.SingleViewAdapter.fromView(buildSummary()));
		getConcatAdapter().addAdapter(getEmptyAdapter());
		getConcatAdapter().addAdapter(categoriesAdapter);

		categoriesAdapter.setCategories(categories);
		loadData();

		getBinding().swipeRefresher.setOnRefreshListener(() -> {
			loadData();
			getBinding().swipeRefresher.setRefreshing(false);
		});

		instance = this;
	}

	private View buildSummary() {
		var ctx = requireContext();
		var dp = ctx.getResources().getDisplayMetrics().density;
		var accent = com.biaruuu.anikazu.ui.ThemeManager.accentColor(ctx);
		var family = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.dm_sans_family);

		var row = new android.widget.LinearLayout(ctx);
		row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
		row.setGravity(android.view.Gravity.CENTER_VERTICAL);
		row.setPadding((int) (16 * dp), (int) (4 * dp), (int) (16 * dp), (int) (8 * dp));
		row.setLayoutParams(new androidx.recyclerview.widget.RecyclerView.LayoutParams(-1, -2));

		summaryView = new android.widget.TextView(ctx);
		summaryView.setTextColor(0xFFB0B4C0);
		summaryView.setTextSize(14);
		if(family != null) summaryView.setTypeface(family);
		row.addView(summaryView, new android.widget.LinearLayout.LayoutParams(0, -2, 1));

		updateSummary();
		return row;
	}

	private void updateSummary() {
		if(summaryView == null) return;
		var total = 0;
		for(var section : shareSections) total += section.count();
		summaryView.setText(shareSections.isEmpty() ? "Your library is empty"
				: total + (total == 1 ? " title" : " titles") + " \u2022 " + shareSections.size() + (shareSections.size() == 1 ? " list" : " lists"));
	}

	public static void notifyDataChanged() {
		if(instance == null) return;

		if(instance.isVisible()) {
			runOnUiThread(() -> {
				if(instance == null) return;
				instance.loadData();
			});
		} else {
			instance.didDataChanged = true;
		}
	}

	@SuppressLint("NotifyDataSetChanged")
	public void loadData() {
		var wasLoadId = ++loadId;
		categories.clear();
		idGenerator.clear();
		categoriesAdapter.notifyDataSetChanged();

		setEmptyData(true);
		getEmptyAdapter().setEnabled(true);

		new Thread(() -> {
			var db = AweryApp.getDatabase();
			var lists = db.getListDao().getAll();
			var categories = new ArrayList<MediaCategoriesAdapter.Category>();

			for(var list : lists) {
				if(list.getId().equals(CATALOG_LIST_BLACKLIST)) continue;

				var mediasProgresses = db.getMediaProgressDao().getAllFromList(list.getId());
				if(mediasProgresses.isEmpty()) continue;

				var dbMediaList = db.getMediaDao().getAllByIds(stream(mediasProgresses)
						.map(CatalogMediaProgress::getGlobalId).toList());

				if(dbMediaList.isEmpty()) continue;

				var mediaList = stream(dbMediaList)
						.map(DBCatalogMedia::toCatalogMedia)
						.toList();

				var category = new MediaCategoriesAdapter.Category(list.getName(), mediaList);
				category.id = idGenerator.getLong();
				category.showCount = true;
				categories.add(category);
			}

			loadCategories(categories, wasLoadId);
		}).start();
	}

	@SuppressLint("NotifyDataSetChanged")
	private void loadCategories(List<MediaCategoriesAdapter.Category> categories, long loadId) {
		if(loadId != this.loadId) return;

		runOnUiThread(() -> {
			if(loadId != this.loadId) return;

			if(categories.isEmpty()) {
				shareSections.clear();
				updateSummary();
				setEmptyData(false,
						getString(R.string.empty_library_title),
						getString(R.string.empty_library_message));

				return;
			}

			this.categories.addAll(categories);

			shareSections.clear();
			for(var c : categories) {
				var posters = new ArrayList<String>();
				for(var m : c.getItems()) {
					var url = m.getBestPoster();
					if(url != null) posters.add(url);
					if(posters.size() >= 9) break;
				}
				shareSections.add(new com.biaruuu.anikazu.ui.ShareCard.Section(c.title, c.getItems().size(), posters));
			}
			updateSummary();
			getEmptyAdapter().setEnabled(false);
			categoriesAdapter.notifyDataSetChanged();

			// We do this to prevent screen from being scrolling a little bit
			runDelayed(() -> {
				if(loadId != this.loadId) return;
				getBinding().catalogCategories.scrollToPosition(0);
			}, 100);
		});
	}
}