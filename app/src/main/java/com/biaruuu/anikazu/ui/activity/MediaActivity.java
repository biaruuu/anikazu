package com.biaruuu.anikazu.ui.activity;

import static com.biaruuu.anikazu.app.AweryApp.enableEdgeToEdge;
import static com.biaruuu.anikazu.app.AweryApp.toast;
import static com.biaruuu.anikazu.util.ui.ViewUtil.setBottomPadding;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.google.android.material.elevation.SurfaceColors;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.databinding.MediaDetailsActivityBinding;
import com.biaruuu.anikazu.extensions.data.CatalogEpisode;
import com.biaruuu.anikazu.extensions.data.CatalogMedia;
import com.biaruuu.anikazu.ui.ThemeManager;
import com.biaruuu.anikazu.ui.fragments.MediaCommentsFragment;
import com.biaruuu.anikazu.ui.fragments.MediaInfoFragment;
import com.biaruuu.anikazu.ui.fragments.MediaPlayFragment;
import com.biaruuu.anikazu.ui.fragments.MediaRelationsFragment;
import com.biaruuu.anikazu.util.MediaUtils;
import com.biaruuu.anikazu.util.Parser;
import com.biaruuu.anikazu.util.ui.FadeTransformer;
import com.biaruuu.anikazu.util.ui.ViewUtil;

import java.io.IOException;
import java.util.Objects;

public class MediaActivity extends AppCompatActivity {
	private static final String TAG = "MediaActivity";
	private MediaDetailsActivityBinding binding;
	private MediaCommentsFragment commentsFragment;
	private CatalogMedia media;
	private Object pendingExtra;

	@SuppressLint("NonConstantResourceId")
	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		ThemeManager.apply(this);
		enableEdgeToEdge(this);
		super.onCreate(savedInstanceState);

		binding = MediaDetailsActivityBinding.inflate(getLayoutInflater());
		binding.pager.setUserInputEnabled(false);
		binding.pager.setPageTransformer(new FadeTransformer());

		ViewUtil.setOnApplyUiInsetsListener(binding.navigation, insets -> {
			if(binding.navigation instanceof NavigationRailView) {
				binding.navigation.setPadding(insets.left, insets.top, 0, 0);
			} else {
				setBottomPadding(binding.navigation, insets.bottom, false);
				getWindow().setNavigationBarColor(SurfaceColors.SURFACE_4.getColor(this));
			}
		});

		if(binding.navigation instanceof NavigationRailView rail) {
			var style = com.google.android.material.R.attr.floatingActionButtonSmallSecondaryStyle;
			var header = new FloatingActionButton(this, null, style);
			header.setImageResource(R.drawable.ic_round_arrow_back_ios_new_24);
			header.setOnClickListener(v -> finish());
			rail.addHeaderView(header);
		}

		try {
			var json = getIntent().getStringExtra("media");
			setMedia(Parser.fromString(CatalogMedia.class, json));
		} catch(IOException e) {
			toast(this, "Failed to load media!", 1);
			Log.e(TAG, "Failed to load media!", e);
			finish();
		}
	}

	public static void handleOptionsClick(@NonNull View anchor, CatalogMedia media) {
		var context = new ContextThemeWrapper(anchor.getContext(), anchor.getContext().getTheme());

		var popup = new PopupMenu(context, anchor);
		popup.getMenu().add(0, 0, 0, R.string.share);
		popup.getMenu().add(0, 1, 0, R.string.blacklist);

		popup.setOnMenuItemClickListener(item -> switch(item.getItemId()) {
			case 0: MediaUtils.shareMedia(context, media); yield true;
			case 1: MediaUtils.blacklistMedia(media, () -> toast("Blacklisted successfully")); yield true;
			default: yield false;
		});

		popup.show();
	}

	@SuppressLint("NonConstantResourceId")
	public void setMedia(CatalogMedia media) {
		this.media = media;
		binding.pager.setAdapter(new PagerAdapter(getSupportFragmentManager(), getLifecycle()));

		var navigation = (NavigationBarView) binding.navigation;
		// Info and watch are one page now, the tabs aren't needed
		binding.navigation.setVisibility(View.GONE);

		navigation.setOnItemSelectedListener(item -> {
			binding.pager.setCurrentItem(switch(item.getItemId()) {
				case R.id.info -> 0;
				case R.id.watch -> 1;
				case R.id.comments -> 2;
				case R.id.relations -> 3;
				default -> throw new IllegalArgumentException("Invalid item id: " + item.getItemId());
			}, false);
			return true;
		});

		launchAction(Objects.requireNonNull(getIntent().getStringExtra("action")));
		setContentView(binding.getRoot());

		// Comments are the only other page. Back returns to the main page first
		getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				if(binding.pager.getCurrentItem() != 1) {
					navigation.setSelectedItemId(R.id.watch);
					return;
				}

				setEnabled(false);
				getOnBackPressedDispatcher().onBackPressed();
			}
		});
	}

	public void launchAction(@NonNull String action, Object payload) {
		var navigation = (NavigationBarView) binding.navigation;

		navigation.setSelectedItemId(switch(action) {
			case MediaUtils.ACTION_INFO, MediaUtils.ACTION_WATCH, MediaUtils.ACTION_RELATIONS -> R.id.watch;

			case MediaUtils.ACTION_COMMENTS -> {
				if(commentsFragment != null) {
					commentsFragment.setEpisode((CatalogEpisode) payload);
				} else {
					pendingExtra = payload;
				}

				yield R.id.comments;
			}

			default -> throw new IllegalArgumentException("Invalid action: " + action);
		});
	}

	public void launchAction(@NonNull String action) {
		launchAction(action, null);
	}

	private class PagerAdapter extends FragmentStateAdapter {

		public PagerAdapter(@NonNull FragmentManager fragmentManager, @NonNull Lifecycle lifecycle) {
			super(fragmentManager, lifecycle);
		}

		@NonNull
		@Override
		public Fragment createFragment(int position) {
			return switch(position) {
				case 0 -> new MediaInfoFragment(media);
				case 1 -> new MediaPlayFragment(media);
				case 3 -> new MediaRelationsFragment(media);

				case 2 -> {
					commentsFragment = new MediaCommentsFragment(media);
					commentsFragment.setEpisode((CatalogEpisode) pendingExtra);
					yield commentsFragment;
				}

				default -> throw new IllegalArgumentException("Invalid position: " + position);
			};
		}

		@Override
		public int getItemCount() {
			return 4;
		}
	}
}