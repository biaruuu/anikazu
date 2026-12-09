package com.mrboomdev.awery.ui.fragments;

import static com.mrboomdev.awery.app.AweryApp.getDatabase;
import static com.mrboomdev.awery.app.AweryApp.isLandscape;
import static com.mrboomdev.awery.app.AweryApp.toast;
import static com.mrboomdev.awery.app.AweryLifecycle.runOnUiThread;
import static com.mrboomdev.awery.data.Constants.alwaysTrue;
import static com.mrboomdev.awery.util.NiceUtils.stream;
import static com.mrboomdev.awery.util.ui.ViewUtil.dpPx;
import static com.mrboomdev.awery.util.ui.ViewUtil.setBottomPadding;
import static com.mrboomdev.awery.util.ui.ViewUtil.setRightPadding;
import static com.mrboomdev.awery.util.ui.ViewUtil.setTopPadding;

import android.content.Intent;
import com.bumptech.glide.Glide;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.mrboomdev.awery.R;
import com.mrboomdev.awery.app.AweryLifecycle;
import com.mrboomdev.awery.app.CrashHandler;
import com.mrboomdev.awery.data.settings.AwerySettings;
import com.mrboomdev.awery.databinding.ItemListDropdownBinding;
import com.mrboomdev.awery.databinding.LayoutLoadingBinding;
import com.mrboomdev.awery.databinding.LayoutWatchVariantsBinding;
import com.mrboomdev.awery.extensions.Extension;
import com.mrboomdev.awery.extensions.ExtensionProvider;
import com.mrboomdev.awery.extensions.ExtensionsFactory;
import com.mrboomdev.awery.extensions.data.CatalogEpisode;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.data.CatalogMediaProgress;
import com.mrboomdev.awery.extensions.data.CatalogSearchResults;
import com.mrboomdev.awery.extensions.support.anivexa.AnivexaAutoProvider;
import com.mrboomdev.awery.extensions.support.anivexa.AnivexaProvider;
import com.mrboomdev.awery.sdk.data.CatalogFilter;
import com.mrboomdev.awery.sdk.util.StringUtils;
import com.mrboomdev.awery.ui.activity.SearchActivity;
import com.mrboomdev.awery.ui.activity.player.PlayerActivity;
import com.mrboomdev.awery.ui.activity.settings.SettingsActivity;
import com.mrboomdev.awery.ui.adapter.MediaPlayEpisodesAdapter;
import com.mrboomdev.awery.util.MediaUtils;
import com.mrboomdev.awery.util.NiceUtils;
import com.mrboomdev.awery.util.Parser;
import com.mrboomdev.awery.util.exceptions.ExceptionDescriptor;
import com.mrboomdev.awery.util.exceptions.ZeroResultsException;
import com.mrboomdev.awery.util.ui.ViewUtil;
import com.mrboomdev.awery.util.ui.adapter.ArrayListAdapter;
import com.mrboomdev.awery.util.ui.adapter.SingleViewAdapter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class MediaPlayFragment extends Fragment implements MediaPlayEpisodesAdapter.OnEpisodeSelectedListener {
	public static final int VIEW_TYPE_VARIANTS = 1;
	public static final int VIEW_TYPE_ERROR = 2;
	public static final int VIEW_TYPE_EPISODE = 3;
	private static final String TAG = "MediaPlayFragment";
	private final Map<ExtensionProvider, ExtensionStatus> sourceStatuses = new HashMap<>();
	private final CatalogFilter queryFilter = new CatalogFilter(CatalogFilter.Type.STRING, "query");
	private final List<CatalogFilter> filters = List.of(queryFilter,
			new CatalogFilter(CatalogFilter.Type.NUMBER, "page", 0));
	private SingleViewAdapter.BindingSingleViewAdapter<LayoutLoadingBinding> placeholderAdapter;
	private SingleViewAdapter.BindingSingleViewAdapter<LayoutWatchVariantsBinding> variantsAdapter;
	private ArrayListAdapter<ExtensionProvider> sourcesDropdownAdapter;
	private ConcatAdapter concatAdapter;
	private List<? extends CatalogEpisode> templateEpisodes;
	private List<ExtensionProvider> providers;
	private MediaPlayEpisodesAdapter episodesAdapter;
	private RecyclerView recycler;
	private ExtensionProvider selectedSource;
	private ViewMode viewMode;
	private CatalogMedia media;
	private boolean autoChangeSource = true, changeSettings = true;
	private int currentSourceIndex = 0;
	private long loadId;

	public enum ViewMode { GRID, LIST }

	@Override
	public void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putString("media", media.toString());
	}

	@Override
	public void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		if(savedInstanceState != null) {
			try {
				var mediaJson = savedInstanceState.getString("media");
				if(mediaJson == null) return;

				setMedia(Parser.fromString(CatalogMedia.class, mediaJson));
			} catch(IOException e) {
				Log.e(TAG, "Failed to restore media!", e);
				toast("Failed to restore media!", 1);
			}
		}
	}

	@Override
	public void onEpisodeSelected(@NonNull CatalogEpisode episode, @NonNull ArrayList<CatalogEpisode> episodes) {
		startPlayback(requireContext(), media, selectedSource, episode, episodes);
	}

	/** The player is the episode's page: video on top, details and the next episode below. */
	private void openEpisodePage(@NonNull CatalogEpisode episode, @NonNull ArrayList<CatalogEpisode> episodes) {
		startPlayback(requireContext(), media, selectedSource, episode, episodes);
	}

	/** Starts the player and remembers the episode in the Library. */
	public static void startPlayback(
			@NonNull android.content.Context context,
			@NonNull CatalogMedia media,
			ExtensionProvider source,
			@NonNull CatalogEpisode episode,
			@NonNull ArrayList<CatalogEpisode> episodes
	) {
		PlayerActivity.selectSource(source);

		var intent = new Intent(context, PlayerActivity.class);
		intent.putExtra("episode", episode);
		intent.putParcelableArrayListExtra("episodes", episodes);
		intent.putExtra("series", media.getTitle());
		intent.putExtra("global_id", media.globalId);
		intent.putExtra("series_art", media.getBestBanner());

		var extras = com.mrboomdev.awery.util.MediaExtras.cached(media);
		if(extras != null) intent.putExtra("series_rating", extras.rating());
		if(!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		context.startActivity(intent);

		new Thread(() -> {
			var dao = getDatabase().getMediaProgressDao();

			var progress = dao.get(media.globalId);
			if(progress == null) progress = new CatalogMediaProgress(media.globalId);

			if(source != null) progress.lastWatchSource = source.getId();
			progress.lastEpisode = episode.getNumber();

			// Anything you start watching shows up in the Library, otherwise it would stay empty unless a list was picked by hand
			if(progress.getListsCount() == 0) progress.addToList("1");

			try {
				// The Library reads the title, poster and so on from this table
				getDatabase().getMediaDao().insert(com.mrboomdev.awery.data.db.DBCatalogMedia.fromCatalogMedia(media));
				dao.insert(progress);
				com.mrboomdev.awery.ui.fragments.LibraryFragment.notifyDataChanged();
			} catch(Exception e) {
				android.util.Log.e("MediaPlayFragment", "Failed to save to the library", e);
			}
		}).start();
	}

	private enum ExtensionStatus {
		OK, OFFLINE, SERVER_DOWN, BROKEN_PARSER, NOT_FOUND, NONE;

		public boolean isGood() {
			return this == OK;
		}

		public boolean isBad() {
			return this == OFFLINE || this == SERVER_DOWN || this == BROKEN_PARSER || this == NOT_FOUND;
		}

		public boolean isUnknown() {
			return this == NONE;
		}
	}

	public MediaPlayFragment(CatalogMedia media) {
		setMedia(media);
	}

	public MediaPlayFragment() {
		this(null);
	}

	public void setMedia(CatalogMedia media) {
		if(media == null) return;

		this.media = media;
		this.queryFilter.setValue(media.getTitle());

		if(providers == null) {
			return;
		}

		if(providers.isEmpty()) {
			handleExceptionUi(null, new ZeroResultsException("No extensions was found", R.string.no_extensions_found));
			variantsAdapter.setEnabled(false);
			return;
		}

		new Thread(() -> {
			var progress = getDatabase().getMediaProgressDao().get(media.globalId);
			var mediaSource = ExtensionsFactory.getExtensionProvider(0, media.globalId);

			if(progress != null) {
				providers = new ArrayList<>(providers);

				providers.sort((a, b) -> {
					if(a.getId().equals(progress.lastWatchSource)) return -1;
					if(b.getId().equals(progress.lastWatchSource)) return 1;
					return 0;
				});

				sourcesDropdownAdapter.setItems(providers);
			}

			if(mediaSource != null) {
				mediaSource.getEpisodes(0, media, new ExtensionProvider.ResponseCallback<>() {
					@Override
					public void onSuccess(List<? extends CatalogEpisode> catalogEpisodes) {
						templateEpisodes = catalogEpisodes;
						runOnUiThread(() -> selectProvider(providers.get(0)));
					}

					@Override
					public void onFailure(Throwable e) {
						// Don't merge any data. Just load original data
						runOnUiThread(() -> selectProvider(providers.get(0)));
					}
				});
			}
		}).start();
	}

	@Override
	public void onResume() {
		super.onResume();
		if(trailerView != null) trailerView.resumePlayback();
		if(alwaysTrue()) return;

		if(changeSettings) {
			var prefs = AwerySettings.getInstance(requireContext());
			var viewMode = StringUtils.parseEnum(prefs.getString("settings_ui_episodes_mode"), ViewMode.LIST);

			if(viewMode != this.viewMode) {
				this.viewMode = viewMode;

				recycler.setLayoutManager(switch(viewMode) {
					case LIST -> new LinearLayoutManager(requireContext());

					case GRID -> {
						var columnsCount = new AtomicInteger(3);
						var layoutManager = new GridLayoutManager(requireContext(), columnsCount.get());

						ViewUtil.setOnApplyUiInsetsListener(recycler, insets -> {
							var padding = ViewUtil.dpPx(8);
							ViewUtil.setVerticalPadding(recycler, padding + padding * 2);
							ViewUtil.setHorizontalPadding(recycler, insets.left + padding, insets.right + padding);

							float columnSize = ViewUtil.dpPx(80);
							float freeSpace = getResources().getDisplayMetrics().widthPixels - (padding * 2) - insets.left - insets.right;
							columnsCount.set((int)(freeSpace / columnSize));
							layoutManager.setSpanCount(columnsCount.get());
						});

						layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
							@Override
							public int getSpanSize(int position) {
								/* Don't ask. I don't know how it is working, so please don't ask about it. */
								return (concatAdapter.getItemViewType(position) == VIEW_TYPE_EPISODE) ? 1 : columnsCount.get();
							}
						});

						yield layoutManager;
					}
				});
			}
		}

		changeSettings = false;
	}

	@Override
	public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
		providers = stream(ExtensionsFactory.getExtensions(Extension.FLAG_WORKING))
				.map(extension -> extension.getProviders(ExtensionProvider.FEATURE_MEDIA_WATCH))
				.flatMap(NiceUtils::stream)
				// Users don't choose servers. Only the automatic built-in provider is used.
				.filter(provider -> provider instanceof AnivexaAutoProvider)
				.toList();

		sourcesDropdownAdapter = new ArrayListAdapter<>((item, recycled, parent) -> {
			if(recycled == null) {
				var inflater = LayoutInflater.from(parent.getContext());
				var binding = ItemListDropdownBinding.inflate(inflater, parent, false);
				recycled = binding.getRoot();
			}

			TextView title = recycled.findViewById(R.id.title);
			ImageView icon = recycled.findViewById(R.id.icon);

			title.setText(item.getName());

			var status = sourceStatuses.get(item);

			if(status != null) {
				var statusColor = status == ExtensionStatus.OK ? Color.GREEN : Color.RED;

				var iconRes = switch(status) {
					case OK -> R.drawable.ic_check;
					case BROKEN_PARSER -> R.drawable.ic_round_error_24;
					case SERVER_DOWN -> R.drawable.ic_round_block_24;
					case OFFLINE -> R.drawable.ic_round_signal_no_internet_24;
					case NOT_FOUND -> R.drawable.round_exposure_zero_24;
					case NONE -> null;
				};

				if(iconRes != null) {
					icon.setImageResource(iconRes);
					icon.setVisibility(View.VISIBLE);
					ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(statusColor));
				} else {
					icon.setVisibility(View.GONE);
				}
			} else {
				icon.setVisibility(View.GONE);
			}

			return recycled;
		}, providers);

		var more = "Search manually";
		var titles = new ArrayList<>(media.titles);
		titles.add(more);

		var titlesAdapter = new ArrayListAdapter<>((item, recycled, parent) -> {
			if(recycled == null) {
				var inflater = LayoutInflater.from(parent.getContext());
				var binding = ItemListDropdownBinding.inflate(inflater, parent, false);
				recycled = binding.getRoot();
			}

			TextView title = recycled.findViewById(R.id.title);
			title.setText(item);

			return recycled;
		}, titles);

		variantsAdapter.getBinding((binding) -> {
			bindHeader(binding);
			binding.sourceDropdown.setAdapter(sourcesDropdownAdapter);
			binding.sourceWrapper.setVisibility(View.GONE);
			binding.searchDropdown.setAdapter(titlesAdapter);

			binding.sourceDropdown.setOnItemClickListener((parent, _view, position, id) -> {
				episodesAdapter.setItems(null, null);
				selectProvider(providers.get(position));
				autoChangeSource = false;
			});

			binding.searchDropdown.setOnItemClickListener((parent, _view, position, id) -> {
				var title = titles.get(position);

				if(selectedSource == null) {
					if(title.equals(more)) {
						binding.searchDropdown.setText(queryFilter.getStringValue(), false);
					}

					toast("You haven't selected any source!", 1);
					return;
				}

				if(title.equals(more)) {
					binding.searchDropdown.setText(queryFilter.getStringValue(), false);

					var intent = new Intent(requireContext(), SearchActivity.class);
					intent.putExtra("source", selectedSource.getId());
					intent.putExtra("query", queryFilter.getStringValue());
					intent.putExtra("select", true);

					AweryLifecycle.startActivityForResult(requireContext(), intent, result -> {
						if(result == null) return;

						var mediaJson = result.getStringExtra("media");
						if(mediaJson == null) return;

						try {
							var media = Parser.fromString(CatalogMedia.class, mediaJson);
							binding.searchDropdown.setText(media.getTitle(), false);
							queryFilter.setValue(media.getTitle());

							placeholderAdapter.getBinding(placeholder -> {
								placeholder.progressBar.setVisibility(View.VISIBLE);
								placeholder.info.setVisibility(View.GONE);

								placeholderAdapter.setEnabled(true);
								episodesAdapter.setItems(media, Collections.emptyList());

								autoChangeSource = false;
								episodesAdapter.setItems(null, null);
								loadEpisodesFromSource(selectedSource, media);
							});
						} catch(IOException e) {
							CrashHandler.showErrorDialog(requireContext(), e);
						}
					});
				} else {
					episodesAdapter.setItems(null, null);
					autoChangeSource = false;
					queryFilter.setValue(title);
					selectProvider(selectedSource);
				}
			});

			/*binding.options.setOnClickListener(v -> {
				var intent = new Intent(requireContext(), SettingsActivity.class);
				intent.putExtra("path", "settings_ui_episodes");
				startActivity(intent);
				changeSettings = true;
			});*/
		});

		setMedia(media);
	}

	private TextView topTitle;
	private com.google.android.material.button.MaterialButton barPlay, barBookmark;

	/** Top bar that fills in as the artwork scrolls away, the close and menu buttons and the bottom bar. */
	private void setupChrome(@NonNull View root, @NonNull LinearLayoutManager layoutManager) {
		topTitle = root.findViewById(R.id.top_title);
		barPlay = root.findViewById(R.id.bar_play);
		barBookmark = root.findViewById(R.id.bar_bookmark);

		var topBackground = root.findViewById(R.id.top_bar_background);
		var bottomBar = root.findViewById(R.id.bottom_bar);

		bottomBar.setBackground(new android.graphics.drawable.GradientDrawable(
				android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
				new int[]{ 0x00000000, com.mrboomdev.awery.app.AweryApp.resolveAttrColor(requireContext(), android.R.attr.colorBackground) & 0x00FFFFFF | 0xEE000000,
						com.mrboomdev.awery.app.AweryApp.resolveAttrColor(requireContext(), android.R.attr.colorBackground) }));

		root.findViewById(R.id.top_close).setOnClickListener(v -> requireActivity().finish());

		root.findViewById(R.id.top_more).setOnClickListener(v -> {
			var menu = new PopupMenu(v.getContext(), v);
			menu.getMenu().add(0, 0, 0, "Share");
			menu.getMenu().add(0, 1, 1, "Seasons");

			menu.setOnMenuItemClickListener(item -> {
				if(media == null) return true;

				if(item.getItemId() == 0) MediaUtils.shareMedia(requireContext(), media);
				else {
					var id = media.getId("anilist");
					if(id != null) com.mrboomdev.awery.ui.activity.SeasonsActivity.launch(requireContext(), Integer.parseInt(id));
				}

				return true;
			});

			menu.show();
		});

		recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
			@Override
			public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
				var first = layoutManager.findViewByPosition(0);
				var heroHeight = Math.max(1, dpPx(300));
				var offset = first == null ? Integer.MAX_VALUE : -first.getTop();
				var fraction = Math.max(0f, Math.min(1f, (offset - heroHeight * .5f) / (heroHeight * .5f)));

				topBackground.setAlpha(fraction);
				topTitle.setAlpha(fraction);
			}
		});
	}

	/** The visible "Start Watching" button mirrors the (hidden) one the loading code updates. */
	private void bindBottomBar(@NonNull LayoutWatchVariantsBinding binding) {
		if(barPlay == null) return;

		binding.playFirst.addTextChangedListener(new android.text.TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
			@Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

			@Override
			public void afterTextChanged(android.text.Editable s) {
				barPlay.setText(s);
				barPlay.setEnabled(binding.playFirst.isEnabled());
			}
		});

		barPlay.setOnClickListener(v -> binding.playFirst.performClick());
		barBookmark.setOnClickListener(v -> binding.actionBookmark.performClick());
	}

	/** "Sort by: Oldest / Newest", the current one in the accent colour. */
	private void showSortSheet() {
		var context = requireContext();
		var sheet = new com.google.android.material.bottomsheet.BottomSheetDialog(context);
		var column = new android.widget.LinearLayout(context);
		column.setOrientation(android.widget.LinearLayout.VERTICAL);
		column.setPadding(0, dpPx(16), 0, dpPx(24));

		var header = new TextView(context);
		header.setText("Sort by:");
		header.setGravity(android.view.Gravity.CENTER);
		header.setTextSize(16);
		header.setPadding(0, 0, 0, dpPx(8));
		header.setTextColor(com.mrboomdev.awery.app.AweryApp.resolveAttrColor(context, android.R.attr.textColorSecondary));
		column.addView(header);

		for(var ascending : new boolean[]{ true, false }) {
			var row = new TextView(context);
			row.setText(ascending ? "Oldest" : "Newest");
			row.setGravity(android.view.Gravity.CENTER);
			row.setTextSize(22);
			row.setPadding(0, dpPx(18), 0, dpPx(18));
			row.setTextColor(ascending == episodesAscending
					? com.mrboomdev.awery.app.AweryApp.resolveAttrColor(context, androidx.appcompat.R.attr.colorPrimary)
					: com.mrboomdev.awery.app.AweryApp.resolveAttrColor(context, android.R.attr.textColorPrimary));

			row.setOnClickListener(v -> {
				episodesAscending = ascending;
				episodesAdapter.setAscending(ascending);
				if(shownEpisodes != null && !onSimilarTab) episodesAdapter.setItems(media, shownEpisodes);
				sheet.dismiss();
			});

			column.addView(row);
		}

		sheet.setContentView(column);
		sheet.show();
	}

	/** The bookmark is filled while the title is in one of the lists. */
	private void refreshBookmark(@NonNull LayoutWatchVariantsBinding binding) {
		if(media == null) return;

		MediaUtils.loadBookmarkState(media, saved -> {
			if(!isAdded()) return;
			var icon = androidx.core.content.ContextCompat.getDrawable(requireContext(),
					saved ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark_outlined);

			// "+ My List" until it is saved, then the filled bookmark
			binding.actionBookmark.setIcon(saved ? icon : androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_add));
			binding.actionBookmark.setText(saved ? "In My List" : "My List");
			if(barBookmark != null) barBookmark.setIcon(icon);
		});
	}

	/** The anime's own logo in place of the plain title, when TMDB has one. */
	private void loadLogo(@NonNull LayoutWatchVariantsBinding binding) {
		var titles = media.titles != null ? media.titles : java.util.List.of(media.getTitle());

		new Thread(() -> {
			var url = com.mrboomdev.awery.extensions.support.anivexa.TitleLogo.find(requireContext().getApplicationContext(), titles);
			if(url == null) return;

			runOnUiThread(() -> {
				if(!isAdded()) return;

				Glide.with(binding.heroLogo).load(url).override(900, 360)
						.listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
							@Override
							public boolean onLoadFailed(@Nullable com.bumptech.glide.load.engine.GlideException e, Object model, @NonNull com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, boolean isFirstResource) {
								return false;
							}

							@Override
							public boolean onResourceReady(@NonNull android.graphics.drawable.Drawable resource, @NonNull Object model, com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, @NonNull com.bumptech.glide.load.DataSource dataSource, boolean isFirstResource) {
								binding.heroLogo.setVisibility(View.VISIBLE);
								binding.watchTitle.setVisibility(View.GONE);
								return false;
							}
						})
						.into(binding.heroLogo);
			});
		}, "details-logo").start();
	}

	/** DM Sans on everything in the header, like Crunchyroll's text, keeping each view's bold or regular weight. */
	private void applyFont(@NonNull View view) {
		var family = androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.dm_sans_family);
		if(family == null) return;
		applyFont(view, family);
	}

	private static void applyFont(@NonNull View view, @NonNull android.graphics.Typeface family) {
		if(view instanceof TextView text) {
			var current = text.getTypeface();
			var bold = current != null && (current.isBold() || android.os.Build.VERSION.SDK_INT >= 28 && current.getWeight() >= 600);
			text.setTypeface(android.graphics.Typeface.create(family, bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
		}

		if(view instanceof ViewGroup group) {
			for(int i = 0; i < group.getChildCount(); i++) applyFont(group.getChildAt(i), family);
		}
	}

	private void bindMeta(@NonNull LayoutWatchVariantsBinding binding, @NonNull com.mrboomdev.awery.util.MediaExtras.Extras extras) {
		binding.heroFormat.setText(extras.rating());
		binding.heroFormat.setVisibility(extras.rating() == null ? View.GONE : View.VISIBLE);

		var audio = extras.audio() == null ? "Subtitled" : extras.audio();
		binding.heroStatus.setText(com.mrboomdev.awery.util.Diamonds.format("\u2022 " + audio + " \u2022"));
		binding.heroStatus.setVisibility(View.VISIBLE);
	}

	/** Title, tagline and description come from AniList, no searching is involved. */
	private void bindHeader(@NonNull LayoutWatchVariantsBinding binding) {
		if(media == null) return;

		applyFont(binding.getRoot());
		if(barPlay != null) applyFont(barPlay);

		binding.watchTitle.setText(media.getTitle());
		if(topTitle != null) topTitle.setText(media.getTitle());
		bindBottomBar(binding);

		// ---- Hero: poster first, the trailer fades in over it when it starts ----
		var metrics = getResources().getDisplayMetrics();
		binding.hero.getLayoutParams().height = isLandscape()
				? (int) (metrics.heightPixels * .75f) : (int) Math.min(metrics.heightPixels * .56f, dpPx(520));

		// The logo grows with the screen but never takes over the artwork
		var heroHeight = binding.hero.getLayoutParams().height;
		binding.heroLogo.setMaxWidth((int) Math.min(metrics.widthPixels * .62f, dpPx(340)));
		binding.heroLogo.setMaxHeight((int) Math.min(heroHeight * .22f, dpPx(150)));

		Glide.with(binding.heroImage).load(media.getBestPoster()).into(binding.heroImage);
		loadHdHero(binding);

		var scrimColor = com.mrboomdev.awery.app.AweryApp.resolveAttrColor(requireContext(),
				com.google.android.material.R.attr.colorSurface);

		// Dark at the top so the buttons read on any artwork, and dark again behind the logo, the middle stays clear
		var base = scrimColor & 0x00FFFFFF;

		binding.heroScrim.setBackground(new android.graphics.drawable.GradientDrawable(
				android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
				new int[]{ 0xFA000000, 0xCC000000, 0x73000000, 0x00000000, 0x00000000, 0x33000000, base | 0xAA000000, base | 0xE6000000, scrimColor }));

		ViewUtil.setTopMargin(binding.heroBack, topInset + dpPx(12));
		ViewUtil.setTopMargin(binding.heroMute, topInset + dpPx(12));
		binding.heroBack.setOnClickListener(v -> requireActivity().finish());

		if(media.averageScore != null) {
			var stars = Math.max(0f, Math.min(5f, media.averageScore / 2f));
			binding.heroStars.setRating(stars);
			binding.heroStars.setVisibility(View.VISIBLE);
			var prefix = "Average: ";
			var value = String.format(java.util.Locale.US, "%.1f", stars);
			var rating = new android.text.SpannableString(prefix + value);
			rating.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), prefix.length(), rating.length(), 0);
			rating.setSpan(new android.text.style.RelativeSizeSpan(1.45f), prefix.length(), rating.length(), 0);
			binding.heroRating.setText(rating);
			binding.heroRating.setVisibility(View.VISIBLE);
		} else {
			binding.heroRating.setVisibility(View.GONE);
			binding.heroStars.setVisibility(View.GONE);
		}

		// Rectangular quality badge like the age rating on Crunchyroll, the year goes with the status
		binding.heroFormat.setVisibility(View.INVISIBLE);

		// Age rating, "Dub | Sub" and a long list of genres, like Crunchyroll
		var allGenres = new java.util.LinkedHashSet<String>();
		if(media.genres != null) allGenres.addAll(media.genres);
		if(media.tags != null) for(var tag : media.tags) if(tag.getName() != null) allGenres.add(tag.getName());

		var genres = String.join(", ", new java.util.ArrayList<>(allGenres).subList(0, Math.min(4, allGenres.size())));
		binding.watchTagline.setText(genres);
		binding.watchTagline.setVisibility(genres.isEmpty() ? View.GONE : View.VISIBLE);

		var requested = media;
		var quick = com.mrboomdev.awery.util.MediaExtras.quick(media);
		bindMeta(binding, quick);

		com.mrboomdev.awery.util.MediaExtras.load(requireContext(), media, extras -> {
			if(!isAdded() || requested != media) return;
			bindMeta(binding, extras);
		});

		loadLogo(binding);
		startTrailer(binding);
		startCountdown(binding);

		// ---- Actions ----
		binding.actionBookmark.setOnClickListener(v -> MediaUtils.openMediaBookmarkMenu(requireContext(), media,
				() -> refreshBookmark(binding)));
		refreshBookmark(binding);
		binding.actionShare.setOnClickListener(v -> MediaUtils.shareMedia(requireContext(), media));

		binding.downloadAll.setOnClickListener(v ->
				com.mrboomdev.awery.util.Toasts.info(requireContext(), "Download is coming soon"));

		setupTabs(binding);


		binding.episodesSort.setOnClickListener(v -> showSortSheet());

		// ---- Synopsis ----
		if(media.description == null || media.description.isBlank()) {
			binding.watchDescription.setVisibility(View.GONE);
			binding.descriptionMore.setVisibility(View.GONE);
		} else {
			binding.watchDescription.setText(android.text.Html.fromHtml(media.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim());

			// "More Details" opens the full page: synopsis, Content Advisory, Duration, Audio and Subtitles
			View.OnClickListener more = v -> {
				var all = new java.util.LinkedHashSet<String>();
				if(media.genres != null) all.addAll(media.genres);
				if(media.tags != null) for(var tag : media.tags) if(tag.getName() != null) all.add(tag.getName());

				var extras = com.mrboomdev.awery.util.MediaExtras.quick(media);
				var id = media.getId("anilist");

				com.mrboomdev.awery.ui.activity.MediaDetailsActivity.launch(requireContext(), media.getTitle(),
						android.text.Html.fromHtml(media.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim(),
						extras.rating(), extras.audio(), new ArrayList<>(all),
						shownEpisodes == null ? 0 : shownEpisodes.size(),
						id != null && id.matches("\\d+") ? Integer.parseInt(id) : -1);
			};

			binding.watchDescription.setOnClickListener(more);
			binding.descriptionMore.setOnClickListener(more);
		}

		loadSeasons(binding);
	}

	private final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
	private Runnable tickerTask;
	private boolean countdownRequested;

	/** "Episode 11 in 6d 3h 50m 17s", ticking every second, for shows that are still airing. */
	private void startCountdown(@NonNull LayoutWatchVariantsBinding binding) {
		var anilistId = media != null ? media.getId("anilist") : null;
		if(anilistId == null || countdownRequested) return;
		countdownRequested = true;

		var appContext = requireContext().getApplicationContext();

		new Thread(() -> {
			var airing = com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.loadNextAiring(appContext, Integer.parseInt(anilistId));
			if(airing == null) return;

			runOnUiThread(() -> {
				if(!isAdded()) return;

				var image = media.getBestBanner();
				if(image != null) Glide.with(binding.countdownImage).load(image).into(binding.countdownImage);

				binding.countdownTitle.setText("Episode " + airing.episode());
				binding.countdownRow.setVisibility(View.VISIBLE);

				tickerTask = new Runnable() {
					@Override
					public void run() {
						var left = airing.airingAtSeconds() - System.currentTimeMillis() / 1000;

						if(left <= 0) {
							binding.countdownTime.setText("Airing now");
							return;
						}

						var days = left / 86400;
						var text = (days > 0 ? days + "d " : "") + (left % 86400) / 3600 + "h " + (left % 3600) / 60 + "m " + left % 60 + "s";
						binding.countdownTime.setText("in " + text);
						ticker.postDelayed(this, 1000);
					}
				};

				tickerTask.run();
			});
		}, "Watch-countdown").start();
	}

	private int topInset;
	private boolean episodesAscending = true;
	private List<? extends CatalogEpisode> shownEpisodes;
	private com.mrboomdev.awery.ui.widgets.TrailerView trailerView;
	private boolean trailerMuted = true, trailerRequested;

	/** Plays the trailer behind the hero. The poster stays visible until the video really starts. */
	private void startTrailer(@NonNull LayoutWatchVariantsBinding binding) {
		var anilistId = media != null ? media.getId("anilist") : null;
		if(anilistId == null || trailerRequested) return;
		trailerRequested = true;

		var appContext = requireContext().getApplicationContext();

		new Thread(() -> {
			var videoId = com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.loadTrailer(appContext, Integer.parseInt(anilistId));
			if(videoId == null) return;

			runOnUiThread(() -> {
				if(!isAdded()) return;

				var view = new com.mrboomdev.awery.ui.widgets.TrailerView(requireContext());
				view.setAlpha(0f);
				binding.trailerHolder.addView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
				trailerView = view;

				view.play(videoId, trailerMuted, new com.mrboomdev.awery.ui.widgets.TrailerView.Listener() {
					@Override
					public void onPlaying() {
						view.animate().alpha(1f).setDuration(500).start();
						binding.heroMute.setVisibility(View.VISIBLE);
					}

					@Override
					public void onFailed() {
						binding.trailerHolder.removeView(view);
						view.release();
						if(trailerView == view) trailerView = null;
					}
				});

				binding.heroMute.setOnClickListener(v -> {
					trailerMuted = !trailerMuted;
					view.setMuted(trailerMuted);
					binding.heroMute.setAlpha(trailerMuted ? .6f : 1f);
				});
			});
		}, "Watch-trailer").start();
	}

	@Override
	public void onPause() {
		super.onPause();
		if(trailerView != null) trailerView.pausePlayback();
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		ticker.removeCallbacksAndMessages(null);
		countdownRequested = false;

		if(trailerView != null) {
			trailerView.release();
			trailerView = null;
		}

		trailerRequested = false;
	}

	private boolean seasonsRequested, onSimilarTab, similarRequested;

	/** Crossfades a clean TMDB backdrop over the AniList cover when one exists (1920px wide). */
	private void loadHdHero(@NonNull LayoutWatchVariantsBinding binding) {
		var appContext = requireContext().getApplicationContext();
		var titles = new ArrayList<String>();
		if(media.titles != null) titles.addAll(media.titles);
		if(titles.isEmpty() && media.getTitle() != null) titles.add(media.getTitle());

		new Thread(() -> {
			var url = com.mrboomdev.awery.extensions.support.anivexa.TitleLogo.backdrop(appContext, titles);
			if(url == null) return;

			runOnUiThread(() -> {
				if(!isAdded()) return;

				// Plain load: a crossfade keeps the old (recycled) bitmap around and crashes while drawing
				Glide.with(binding.heroImage).load(url).override(1080, 1350).into(binding.heroImage);
			});
		}, "details-hd-hero").start();
	}

	private void setupTabs(@NonNull LayoutWatchVariantsBinding binding) {
		if(binding.detailsTabs.getTabCount() > 0) return;

		binding.detailsTabs.addTab(binding.detailsTabs.newTab().setText("Episodes"));
		binding.detailsTabs.addTab(binding.detailsTabs.newTab().setText("More Like This"));

		binding.detailsTabs.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener() {
			@Override
			public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab tab) {
				onSimilarTab = tab.getPosition() == 1;
				binding.episodesHeader.setVisibility(onSimilarTab ? View.GONE : View.VISIBLE);
				binding.similarList.setVisibility(onSimilarTab ? View.VISIBLE : View.GONE);

				if(onSimilarTab) {
					episodesAdapter.setItems(media, Collections.emptyList());
					loadSimilar(binding);
				} else if(shownEpisodes != null) {
					episodesAdapter.setItems(media, shownEpisodes);
				}
			}

			@Override public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
			@Override public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
		});
	}

	private void loadSimilar(@NonNull LayoutWatchVariantsBinding binding) {
		var anilistId = media != null ? media.getId("anilist") : null;
		if(anilistId == null || similarRequested) return;
		similarRequested = true;

		var appContext = requireContext().getApplicationContext();

		new Thread(() -> {
			try {
				var items = com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.loadSimilar(appContext, Integer.parseInt(anilistId));

				runOnUiThread(() -> {
					if(!isAdded()) return;

					if(items.isEmpty()) {
						similarRequested = false;
						com.mrboomdev.awery.util.Toasts.info(requireContext(), "No similar titles found");
						return;
					}

					var columnWidth = getResources().getDimension(com.mrboomdev.awery.R.dimen.similar_min_column);
					var columns = Math.max(3, (int) (getResources().getDisplayMetrics().widthPixels / columnWidth));
					binding.similarList.setLayoutManager(new GridLayoutManager(requireContext(), columns));
					binding.similarList.setAdapter(new SimilarAdapter(items));
				});
			} catch(Exception e) {
				Log.e(TAG, "Failed to load similar titles", e);

				runOnUiThread(() -> {
					similarRequested = false;
					if(isAdded()) com.mrboomdev.awery.util.Toasts.error(requireContext(), "Couldn't load similar titles");
				});
			}
		}, "Watch-similar").start();
	}

	private final class SimilarAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
		private final List<com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.Season> items;

		SimilarAdapter(List<com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.Season> items) {
			this.items = items;
		}

		@NonNull
		@Override
		public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			var root = android.view.LayoutInflater.from(parent.getContext())
					.inflate(com.mrboomdev.awery.R.layout.item_similar, parent, false);

			root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT));

			return new RecyclerView.ViewHolder(root) {};
		}

		@Override
		public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
			var item = items.get(position);
			var root = holder.itemView;
			var poster = (ImageView) root.findViewById(com.mrboomdev.awery.R.id.similar_poster);
			var name = (android.widget.TextView) root.findViewById(com.mrboomdev.awery.R.id.similar_name);
			var audio = (android.widget.TextView) root.findViewById(com.mrboomdev.awery.R.id.similar_audio);
			var scrim = root.findViewById(com.mrboomdev.awery.R.id.similar_scrim);
			var logo = (ImageView) root.findViewById(com.mrboomdev.awery.R.id.similar_logo);
			var titleArt = (android.widget.TextView) root.findViewById(com.mrboomdev.awery.R.id.similar_title_art);

			// 2:3 poster, sized from the real column width once laid out
			var columnWidth = getResources().getDimension(com.mrboomdev.awery.R.dimen.similar_min_column);
			var columns = Math.max(3, (int) (getResources().getDisplayMetrics().widthPixels / columnWidth));
			var width = (getResources().getDisplayMetrics().widthPixels - dpPx(20)) / columns - dpPx(12);
			poster.getLayoutParams().height = (int) (width * 1.5f);

			name.setText(item.title());
			audio.setText("");
			scrim.setVisibility(View.GONE);
			logo.setVisibility(View.GONE);
			titleArt.setVisibility(View.GONE);
			root.setTag(item);

			Glide.with(poster).load(item.cover()).into(poster);

			// Title artwork and "Dub | Sub" like on the home cards
			var lookup = new CatalogMedia("ANILIST;;;ANILIST;;;" + item.id());
			lookup.titles.add(item.title());
			lookup.setId("anilist", String.valueOf(item.id()));

			com.mrboomdev.awery.util.MediaExtras.load(requireContext(), lookup, extras -> {
				if(root.getTag() != item || !isAdded()) return;

				audio.setText(extras.audio() == null ? "Subtitled" : extras.audio());
				scrim.setVisibility(View.VISIBLE);

				if(extras.logo() == null) {
					titleArt.setText(item.title());
					titleArt.setVisibility(View.VISIBLE);
				} else {
					logo.setVisibility(View.VISIBLE);
					Glide.with(logo).load(extras.logo()).override(400, 160).into(logo);
				}
			});

			holder.itemView.setOnClickListener(v -> {
				com.mrboomdev.awery.util.Toasts.info(requireContext(), "Opening " + item.title() + "…");
				var appContext = requireContext().getApplicationContext();

				new Thread(() -> {
					try {
						var target = com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.loadMedia(appContext, item.id());
						runOnUiThread(() -> {
							if(isAdded()) MediaUtils.launchMediaActivity(requireContext(), target, MediaUtils.ACTION_WATCH);
						});
					} catch(Exception e) {
						runOnUiThread(() -> {
							if(isAdded()) com.mrboomdev.awery.util.Toasts.error(requireContext(), "Couldn't open that title");
						});
					}
				}, "similar-open").start();
			});
		}

		@Override
		public int getItemCount() {
			return items.size();
		}
	}

	/** Shows which season is open and sends the viewer to the page with every season, OVA and movie. */
	private void loadSeasons(@NonNull LayoutWatchVariantsBinding binding) {
		var anilistId = media != null ? media.getId("anilist") : null;
		if(anilistId == null || seasonsRequested) return;
		seasonsRequested = true;

		var appContext = requireContext().getApplicationContext();
		var currentId = Integer.parseInt(anilistId);

		binding.seasonRow.setOnClickListener(v ->
				com.mrboomdev.awery.ui.activity.SeasonsActivity.launch(requireContext(), currentId));

		new Thread(() -> {
			try {
				var seasons = com.mrboomdev.awery.extensions.support.anivexa.SeasonsApi.load(appContext, currentId);

				var label = "Season 1";
				int number = 0;

				for(var season : seasons) {
					var format = season.format() == null ? "" : season.format();
					var special = format.equals("MOVIE") || format.equals("OVA")
							|| format.equals("SPECIAL") || format.equals("ONA");

					var current = "Season " + (special ? number : ++number);

					if(season.id() == currentId) {
						label = switch(format) {
							case "MOVIE" -> "Movie";
							case "OVA" -> "SP: OVA";
							case "SPECIAL" -> "SP: Special";
							case "ONA" -> "SP: ONA";
							default -> current;
						};

						break;
					}
				}

				var finalLabel = label;
				runOnUiThread(() -> {
					if(isAdded()) binding.seasonLabel.setText(finalLabel);
				});
			} catch(Exception e) {
				Log.e(TAG, "Failed to load seasons", e);
			}
		}, "Watch-seasons").start();
	}

	private void selectProvider(@NonNull ExtensionProvider provider) {
		variantsAdapter.getBinding((binding) ->
				binding.sourceDropdown.setText(provider.getName(), false));

		selectVariant(provider, null);
		variantsAdapter.getBinding((binding) -> binding.variantWrapper.setVisibility(View.GONE));
	}

	private void selectVariant(ExtensionProvider provider, String variant) {
		variantsAdapter.getBinding((binding) -> {
			binding.variantDropdown.setText(variant, false);
			loadEpisodesFromSource(provider);
		});
	}

	private void loadEpisodesFromSource(@NonNull ExtensionProvider source, CatalogMedia media) {
		var myId = ++loadId;

		variantsAdapter.getBinding(binding -> runOnUiThread(() -> {
			binding.searchStatus.setText("Episodes");
			binding.playFirst.setEnabled(false);
			binding.playFirst.setText("Loading episodes...");
		}));

		source.getEpisodes(0, media, new ExtensionProvider.ResponseCallback<>() {
			@Override
			public void onSuccess(List<? extends CatalogEpisode> episodes) {
				if(source != selectedSource || myId != loadId) return;

				sourceStatuses.put(source, ExtensionStatus.OK);

				episodes = new ArrayList<>(episodes);
				episodes.sort(Comparator.comparing(CatalogEpisode::getNumber));
				//Collections.reverse(episodes);
				var finalEpisodes = episodes;

				if(templateEpisodes != null) {
					for(var episode : episodes) {
						var templateEpisode = stream(templateEpisodes)
								.filter(e -> e.getNumber() == episode.getNumber())
								.findFirst().orElse(null);

						if(templateEpisode == null) {
							continue;
						}

						if(episode.getBanner() == null) {
							episode.setBanner(templateEpisode.getBanner());
						}
					}
				}

				runOnUiThread(() -> {
					variantsAdapter.getBinding(binding -> {
						binding.searchStatus.setText("Episodes  " + finalEpisodes.size());

						if(!finalEpisodes.isEmpty()) {
							var list = new ArrayList<CatalogEpisode>(finalEpisodes);
							shownEpisodes = list;
							var first = list.get(0);
							binding.playFirst.setEnabled(true);
							binding.playFirst.setText("Start Watching E" + (int) first.getNumber());

							// "Continue Watching E5" when something was started, "Rewatch E1" once everything was watched
							new Thread(() -> {
								var progress = com.mrboomdev.awery.app.AweryApp.getDatabase().getMediaProgressDao().get(media.globalId);
								if(progress == null || progress.lastEpisode == null || progress.lastEpisode < 1) return;

								var everythingWatched = true;

								for(var candidate : list) {
									var value = progress.progresses.get(candidate.getNumber());

									if(value == null || value != -1L) {
										everythingWatched = false;
										break;
									}
								}

								var number = (int) (float) progress.lastEpisode;
								var rewatch = everythingWatched;

								runOnUiThread(() -> {
									if(rewatch) {
										binding.playFirst.setText("Rewatch E" + (int) first.getNumber());
										binding.playFirst.setOnClickListener(v -> onEpisodeSelected(first, list));
										return;
									}

									for(var candidate : list) {
										if(candidate.getNumber() != number) continue;

										binding.playFirst.setText("Continue Watching E" + number);
										binding.playFirst.setOnClickListener(v -> onEpisodeSelected(candidate, list));
										break;
									}
								});
							}).start();
							binding.playFirst.setOnClickListener(v -> onEpisodeSelected(first, list));
						}
					});

					placeholderAdapter.setEnabled(false);

					episodesAdapter.setAscending(episodesAscending);
					episodesAdapter.setItems(media, onSimilarTab ? Collections.emptyList() : finalEpisodes);
				});
			}

			@Override
			public void onFailure(@NonNull Throwable e) {
				if(source != selectedSource || myId != loadId) return;

				Log.e(TAG, "Failed to load episodes!", e);

				runOnUiThread(() -> {
					handleExceptionMark(source, e);
					if(autoSelectNextSource()) return;
					handleExceptionUi(source, e);
				});
			}
		});
	}

	private void loadEpisodesFromSource(@NonNull ExtensionProvider source) {
		var myId = ++loadId;

		placeholderAdapter.setEnabled(true);
		this.selectedSource = source;

		placeholderAdapter.getBinding((binding) -> {
			binding.info.setVisibility(View.GONE);
			binding.progressBar.setVisibility(View.VISIBLE);
		});

		runOnUiThread(() -> {
			try {
				episodesAdapter.setItems(media, Collections.emptyList());
			} catch(IllegalStateException e) {
				Log.e(TAG, "Lets hope that the episodes adapter was just created ._.");
			}
		});

		// Anivexa sources are matched by an AniList id, so there is no need to search by a title
		if(source instanceof AnivexaProvider || source instanceof AnivexaAutoProvider) {
			loadEpisodesFromSource(source, media);
			return;
		}

		var lastUsedTitleIndex = new AtomicInteger(0);
		var foundMediaCallback = new AtomicReference<ExtensionProvider.ResponseCallback<CatalogSearchResults<? extends CatalogMedia>>>();

		if(autoChangeSource) {
			queryFilter.setValue(media.titles.get(0));
		}

		variantsAdapter.getBinding((binding) ->
				binding.searchDropdown.setText(queryFilter.getStringValue(), false));

		foundMediaCallback.set(new ExtensionProvider.ResponseCallback<>() {

			@Override
			public void onSuccess(@NonNull CatalogSearchResults<? extends CatalogMedia> mediaList) {
				if(source != selectedSource || myId != loadId) return;
				loadEpisodesFromSource(source, mediaList.get(0));
			}

			@Override
			public void onFailure(Throwable e) {
				var callback = foundMediaCallback.get();
				if(callback == null || myId != loadId) return;

				Log.e(TAG, "Failed to search media!", e);

				runOnUiThread(() -> {
					var context = getContext();
					if(context == null) return;

					if(autoChangeSource && lastUsedTitleIndex.get() < media.titles.size() - 1) {
						var newIndex = lastUsedTitleIndex.incrementAndGet();
						queryFilter.setValue(media.titles.get(newIndex));
						source.searchMedia(context, filters, callback);

						variantsAdapter.getBinding(binding -> runOnUiThread(() -> {
							binding.searchStatus.setText("Episodes");
							binding.searchStatus.setOnClickListener(null);
						}));

						variantsAdapter.getBinding((binding) -> binding.searchDropdown.setText(
								queryFilter.getStringValue(), false));
					} else {
						handleExceptionMark(source, e);
						if(autoSelectNextSource()) return;
						handleExceptionUi(source, e);
					}
				});
			}
		});

		var context = getContext();
		if(context == null) return;

		source.searchMedia(context, filters, foundMediaCallback.get());

		variantsAdapter.getBinding(binding -> runOnUiThread(() -> {
			binding.searchStatus.setText("Episodes");
			binding.searchStatus.setOnClickListener(null);
		}));
	}

	private boolean autoSelectNextSource() {
		if(!autoChangeSource) return false;

		currentSourceIndex++;

		if(currentSourceIndex >= providers.size()) {
			return false;
		}

		selectProvider(providers.get(currentSourceIndex));
		return true;
	}

	private void handleExceptionMark(ExtensionProvider source, Throwable throwable) {
		if(source != selectedSource) return;
		var error = new ExceptionDescriptor(throwable);

		/*sourceStatuses.put(source, switch(ExceptionDescriptor.getReason(throwable)) {
			case SERVER_DOWN -> ExtensionStatus.SERVER_DOWN;
			case OTHER, UNIMPLEMENTED -> ExtensionStatus.BROKEN_PARSER;
		});*/

		if(throwable instanceof ZeroResultsException) sourceStatuses.put(source, ExtensionStatus.NOT_FOUND);
		else if(error.isNetworkException()) sourceStatuses.put(source, ExtensionStatus.OFFLINE);
		else sourceStatuses.put(source, ExtensionStatus.BROKEN_PARSER);
	}

	private void handleExceptionUi(ExtensionProvider source, Throwable throwable) {
		if(source != selectedSource && source != null) return;
		var error = new ExceptionDescriptor(throwable);

		var context = getContext();
		if(context == null) return;

		variantsAdapter.getBinding(binding -> {
			binding.searchStatus.setText("Failed to load episodes");
			binding.searchStatus.setOnClickListener(null);
		});

		placeholderAdapter.getBinding(binding -> runOnUiThread(() -> {
			binding.title.setText(error.getTitle(context));
			binding.message.setText(error.getMessage(context));

			binding.info.setVisibility(View.VISIBLE);
			binding.progressBar.setVisibility(View.GONE);

			placeholderAdapter.setEnabled(true);
		}));
	}

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
		var layoutManager = new LinearLayoutManager(getContext(), LinearLayoutManager.VERTICAL, false);

		variantsAdapter = SingleViewAdapter.fromBindingDynamic(parent ->
				LayoutWatchVariantsBinding.inflate(inflater, parent, false), VIEW_TYPE_VARIANTS);

		placeholderAdapter = SingleViewAdapter.fromBindingDynamic(parent ->
				LayoutLoadingBinding.inflate(inflater, parent, false), VIEW_TYPE_ERROR);

		episodesAdapter = new MediaPlayEpisodesAdapter();
		episodesAdapter.setOnEpisodeSelectedListener(this::openEpisodePage);

		var config = new ConcatAdapter.Config.Builder()
				.setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
				.setIsolateViewTypes(false)
				.build();

		concatAdapter = new ConcatAdapter(config,
				variantsAdapter, episodesAdapter, placeholderAdapter);

		var root = inflater.inflate(R.layout.fragment_media_details, container, false);
		recycler = root.findViewById(R.id.details_recycler);
		recycler.setLayoutManager(layoutManager);
		recycler.setAdapter(concatAdapter);
		recycler.setClipToPadding(false);

		setupChrome(root, layoutManager);

		ViewUtil.setOnApplyUiInsetsListener(root, insets -> {
			topInset = insets.top;
			var bar = root.findViewById(R.id.bottom_bar);
			bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), insets.bottom + dpPx(12));
			bar.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

			recycler.setPadding(recycler.getPaddingLeft(), 0, recycler.getPaddingRight(), insets.bottom + dpPx(110));
			ViewUtil.setTopMargin(root.findViewById(R.id.top_bar_content), insets.top);
			var barBg = root.findViewById(R.id.top_bar_background);
			barBg.getLayoutParams().height = insets.top + dpPx(56);
			barBg.requestLayout();
			setRightPadding(recycler, insets.right);
		}, container);

		return root;
	}
}