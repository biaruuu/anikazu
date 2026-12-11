package com.biaruuu.anikazu.ui.activity.player;

import static androidx.media3.session.SessionResult.RESULT_ERROR_NOT_SUPPORTED;
import static com.biaruuu.anikazu.app.AweryApp.enableEdgeToEdge;
import static com.biaruuu.anikazu.app.AweryApp.toast;
import static com.biaruuu.anikazu.app.AweryLifecycle.cancelDelayed;
import static com.biaruuu.anikazu.app.AweryLifecycle.runDelayed;

import android.annotation.SuppressLint;
import android.app.PictureInPictureParams;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.Rational;
import android.graphics.Color;
import android.view.MotionEvent;
import android.view.ViewGroup;
import androidx.core.graphics.Insets;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.TrackSelectionOverride;
import android.media.audiofx.LoudnessEnhancer;
import androidx.media3.common.Player;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionResult;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerNotificationManager;
import androidx.media3.ui.TimeBar;

import com.bumptech.glide.Glide;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.app.AweryApp;
import com.biaruuu.anikazu.app.AweryNotifications;
import com.biaruuu.anikazu.data.settings.AwerySettings;
import com.biaruuu.anikazu.databinding.ScreenPlayerBinding;
import com.biaruuu.anikazu.databinding.ScreenPlayerPageBinding;
import com.biaruuu.anikazu.extensions.ExtensionProvider;
import com.biaruuu.anikazu.extensions.data.CatalogEpisode;
import com.biaruuu.anikazu.extensions.data.CatalogSubtitle;
import com.biaruuu.anikazu.extensions.data.CatalogVideo;
import com.biaruuu.anikazu.sdk.util.StringUtils;
import com.biaruuu.anikazu.ui.ThemeManager;
import com.biaruuu.anikazu.util.exceptions.ExceptionDescriptor;
import com.biaruuu.anikazu.util.ui.ViewUtil;
import com.biaruuu.anikazu.util.ui.dialog.DialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends AppCompatActivity implements Player.Listener {
	private static final String TAG = "PlayerActivity";
	protected static ExtensionProvider source;
	private static final String ACTION_PAUSE = "pause";
	private static final String ACTION_PREVIOUS = "previous";
	private static final String ACTION_NEXT = "next";
	protected final int SHOW_UI_AFTER_MILLIS = 200;
	protected final int UI_INSETS = WindowInsetsCompat.Type.displayCutout()
			| WindowInsetsCompat.Type.systemGestures()
			| WindowInsetsCompat.Type.statusBars()
			| WindowInsetsCompat.Type.navigationBars();
	protected final Set<View> buttons = new HashSet<>();
	private final PlayerActivityController controller = new PlayerActivityController(this);
	private MediaSession session;
	private PlayerGestures gestures;
	protected ScreenPlayerBinding binding;
	protected Runnable showUiRunnableFromLeft, showUiRunnableFromRight;
	protected boolean areButtonsClickable;
	protected boolean isVideoPaused, isVideoBuffering = true, didSelectedVideo;
	protected int forwardFastClicks, backwardFastClicks;
	protected ArrayList<CatalogEpisode> episodes;
	protected CatalogEpisode episode;
	protected CatalogVideo video;
	private int autoIndex = 0, boostDb = 0;
	private ScreenPlayerPageBinding page;
	@Nullable private Insets lastInsets;
	@Nullable private String seriesTitle, globalId, seriesArt;
	private LoudnessEnhancer enhancer;
	protected ExoPlayer player;
	private final DefaultHttpDataSource.Factory httpDataSourceFactory = new DefaultHttpDataSource.Factory()
			.setAllowCrossProtocolRedirects(true)
			.setUserAgent(com.biaruuu.anikazu.data.Constants.DEFAULT_UA);
	protected int doubleTapSeek, bigSeek;
	private boolean autoSkip = false, autoPlay = true, autoNext = true, holdAutoPlay, firstPlayback = true;
	@Nullable private CatalogEpisode nextEpisode;
	private boolean updatingAudio;
	private final java.util.Set<Object> autoSkipped = new java.util.HashSet<>();
	protected GesturesMode gesturesMode;
	private MediaItem videoItem;

	@SuppressLint("ClickableViewAccessibility")
	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		ThemeManager.apply(this);
		enableEdgeToEdge(this);

		super.onCreate(savedInstanceState);
		loadSettings();

		// The page: the player on top, the episode's details underneath (portrait)
		page = ScreenPlayerPageBinding.inflate(getLayoutInflater());
		binding = ScreenPlayerBinding.inflate(getLayoutInflater(), page.playerHolder, true);
		setContentView(page.getRoot());
		applyFullscreen();
		setupPage();

		gestures = new PlayerGestures(this);
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

		binding.aspectRatioFrame.setAspectRatio(16f / 9f);
		binding.aspectRatioFrame.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);

		applyLookAndSize();

		// The look comes from Settings > Caption size and style (the phone's own caption settings by default)
		com.biaruuu.anikazu.ui.CaptionPrefs.apply(this, binding.subtitleView, 1f);

		var audioAttributes = new AudioAttributes.Builder()
				.setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
				.setUsage(C.USAGE_MEDIA)
				.build();

		player = new ExoPlayer.Builder(this)
				.setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, httpDataSourceFactory)))
				.setSeekBackIncrementMs(doubleTapSeek * 1000L + 1)
				.setSeekForwardIncrementMs(doubleTapSeek * 1000L + 1)
				.setAudioAttributes(audioAttributes, true)
				.build();

		player.setVideoSurfaceView(binding.surfaceView);
		player.addListener(this);

		try {
			boostDb = getSharedPreferences("player", MODE_PRIVATE).getInt("audio_boost_db", 0);
		} catch(Exception ignored) {}

		applyBoost();

		binding.doubleTapBackward.setOnTouchListener((view, event) -> !controlsLocked && gestures.onTouchEventLeft(event));
		binding.doubleTapForward.setOnTouchListener((view, event) -> !controlsLocked && gestures.onTouchEventRight(event));

		binding.doubleTapBackward.setOnClickListener(view -> {
			if(doubleTapSeek == 0 || controlsLocked) {
				controller.toggleUiVisibility();
				return;
			}

			backwardFastClicks++;

			if(backwardFastClicks >= 2) {
				if(showUiRunnableFromLeft != null) {
					cancelDelayed(showUiRunnableFromLeft);
					showUiRunnableFromLeft = null;
				}

				binding.doubleTapBackward.setBackgroundResource(R.drawable.ripple_circle_white);
				//player.seekTo(player.getCurrentPosition() - 10_000);
				player.seekBack();
				controller.updateTimers();
			} else {
				showUiRunnableFromLeft = controller::toggleUiVisibility;
				runDelayed(showUiRunnableFromLeft, SHOW_UI_AFTER_MILLIS);
			}

			runDelayed(() -> {
				backwardFastClicks--;

				if(backwardFastClicks == 0) {
					binding.doubleTapBackward.setBackground(null);
				}
			}, 500);
		});

		binding.doubleTapForward.setOnClickListener(view -> {
			if(doubleTapSeek == 0 || controlsLocked) {
				controller.toggleUiVisibility();
				return;
			}

			forwardFastClicks++;

			if(forwardFastClicks >= 2) {
				if(showUiRunnableFromRight != null) {
					cancelDelayed(showUiRunnableFromRight);
					showUiRunnableFromRight = null;
				}

				binding.doubleTapForward.setBackgroundResource(R.drawable.ripple_circle_white);
				player.seekForward();
				controller.updateTimers();
			} else {
				showUiRunnableFromRight = controller::toggleUiVisibility;
				runDelayed(showUiRunnableFromRight, SHOW_UI_AFTER_MILLIS);
			}

			runDelayed(() -> {
				forwardFastClicks--;

				if(forwardFastClicks == 0) {
					binding.doubleTapForward.setBackground(null);
				}
			}, 500);
		});

		binding.slider.addListener(new TimeBar.OnScrubListener() {
			@Override
			public void onScrubStart(@NonNull TimeBar timeBar, long position) {
				controller.addLockedUiReason("seek");

				player.seekTo(position);
				controller.updateTimers();

				player.pause();
			}

			@Override
			public void onScrubMove(@NonNull TimeBar timeBar, long position) {
				player.seekTo(position);
				controller.updateTimers();
			}

			@Override
			public void onScrubStop(@NonNull TimeBar timeBar, long position, boolean canceled) {
				controller.removeLockedUiReason("seek");

				player.seekTo(position);
				controller.updateTimers();

				if(!isVideoPaused) {
					player.play();
				}
			}
		});

		binding.getRoot().setOnTouchListener((view, event) -> {
			if(event.getAction() == MotionEvent.ACTION_MOVE) return true;
			if(event.getAction() == MotionEvent.ACTION_DOWN) return true;

			controller.toggleUiVisibility();
			return true;
		});

		Runnable updateProgress = new Runnable() {
			@Override
			public void run() {
				if(isDestroyed()) return;
				controller.updateTimers();
				updateSkipButton();
				updateStatusBar();
				runDelayed(this, 500);
			}
		};

		runDelayed(updateProgress, 1_000);
		binding.getRoot().performClick();

		setupButton(binding.exit, this::finish);
		setupButton(binding.settings, controller::openSettingsDialog);
		setupWatchControls();

		binding.quickSkip.setVisibility(View.GONE);

		binding.skipSegment.setOnClickListener(v -> {
			if(currentSegment == null) return;
			var end = (long) (currentSegment.end() * 1000);
			var duration = player.getDuration();

			// An outro that runs to the very end: go straight to the next episode when there is one
			if(duration > 0 && end >= duration - 3000 && player.hasNextMediaItem()) player.seekToNextMediaItem();
			else player.seekTo(duration > 0 ? Math.min(end, duration) : end);

			binding.skipSegment.setVisibility(View.GONE);
		});

		setupButton(binding.pause, () -> {
			if(isVideoBuffering) return;

			if(player.isPlaying()) {
				player.pause();
				controller.addLockedUiReason("pause");
			} else {
				holdAutoPlay = false;
				player.play();
				controller.removeLockedUiReason("pause");
			}

			isVideoPaused = !player.isPlaying();
		});

		setupPip();
		loadData();
		setButtonsClickability(false);
		controller.showUiTemporarily();
	}

	/** Blue accent on the seek bar and sizes that grow with the screen, so a tablet is not a stretched phone. */
	private void applyLookAndSize() {
		var accent = com.biaruuu.anikazu.ui.ThemeManager.accentColor(this);
		binding.slider.setPlayedColor(accent);
		binding.slider.setScrubberColor(accent);

		var width = getResources().getConfiguration().smallestScreenWidthDp;
		var scale = Math.max(1f, Math.min(1.6f, width / 380f));

		var skip = binding.skipSegment;
		skip.setTextSize(12 * scale);
		skip.setIconSize((int) (16 * scale * getResources().getDisplayMetrics().density));
		skip.setCornerRadius((int) (17 * scale * getResources().getDisplayMetrics().density));
		var skipParams = skip.getLayoutParams();
		skipParams.height = (int) (34 * scale * getResources().getDisplayMetrics().density);
		skip.setLayoutParams(skipParams);
		skip.setStrokeColor(android.content.res.ColorStateList.valueOf(accent));
	}

	private void loadSettings() {
		var prefs = AwerySettings.getInstance(this);

		doubleTapSeek = prefs.getInt(AwerySettings.player.DOUBLE_TAP_SEEK_LENGTH);
		bigSeek = 0;

		// Auto skip used to be on by default and got saved that way. It is off unless the user turns it on now
		if(!prefs.contains("settings_player_auto_skip_off_by_default")) {
			prefs.setBoolean(AwerySettings.player.AUTO_SKIP, false);
			prefs.setBoolean("settings_player_auto_skip_off_by_default", true);
			prefs.saveSync();
		}

		autoSkip = prefs.getBoolean(AwerySettings.player.AUTO_SKIP);
		autoPlay = prefs.getBoolean(AwerySettings.player.AUTO_PLAY);
		autoNext = prefs.getBoolean(AwerySettings.player.AUTO_NEXT);

		gesturesMode = StringUtils.parseEnum(
				prefs.getString(AwerySettings.player.GESTURES_MODE),
				GesturesMode.VOLUME_BRIGHTNESS);
	}

	/** Label of the chosen external subtitle. When set, no other text track may show next to it */
	private String externalSubtitleLabel;
	private boolean fixingTracks;

	@Override
	public void onTracksChanged(@NonNull androidx.media3.common.Tracks tracks) {
		if(externalSubtitleLabel == null || fixingTracks || player == null) return;

		androidx.media3.common.Tracks.Group chosen = null;
		var selectedCount = 0;

		for(var group : tracks.getGroups()) {
			if(group.getType() != C.TRACK_TYPE_TEXT) continue;
			if(group.isSelected()) selectedCount++;

			for(int i = 0; i < group.length; i++) {
				if(externalSubtitleLabel.equals(group.getTrackFormat(i).label)) chosen = group;
			}
		}

		// The stream carries its own captions too, so two lines would be drawn on top of each other
		if(chosen != null && selectedCount > 0 && !(selectedCount == 1 && chosen.isSelected())) {
			fixingTracks = true;

			player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
					.clearOverridesOfType(C.TRACK_TYPE_TEXT)
					.addOverride(new TrackSelectionOverride(chosen.getMediaTrackGroup(), 0))
					.build());

			fixingTracks = false;
		}
	}

	@Override
	public void onCues(@NonNull CueGroup cueGroup) {
		if(burnedIn) {
			binding.subtitleView.setCues(java.util.Collections.emptyList());
			return;
		}

		// Every text caption goes to the same spot at the bottom with the standard size, whatever the file says
		var fixed = new java.util.ArrayList<androidx.media3.common.text.Cue>(cueGroup.cues.size());

		for(var cue : cueGroup.cues) {
			if(cue.bitmap != null) fixed.add(cue);
			else fixed.add(cue.buildUpon()
					.setLine(androidx.media3.common.text.Cue.DIMEN_UNSET, androidx.media3.common.text.Cue.TYPE_UNSET)
					.setPosition(androidx.media3.common.text.Cue.DIMEN_UNSET)
					.setPositionAnchor(androidx.media3.common.text.Cue.TYPE_UNSET)
					.setLineAnchor(androidx.media3.common.text.Cue.TYPE_UNSET)
					.setTextSize(androidx.media3.common.text.Cue.DIMEN_UNSET, androidx.media3.common.text.Cue.TYPE_UNSET)
					.setSize(androidx.media3.common.text.Cue.DIMEN_UNSET)
					.setTextAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
					.build());
		}

		binding.subtitleView.setCues(fixed);
	}

	@Override
	public void onIsPlayingChanged(boolean isPlaying) {
		var res = isPlaying ? R.drawable.anim_play_to_pause : R.drawable.anim_pause_to_play;
		Glide.with(this).load(res).into(binding.pause);
	}

	/** English first (title says English / en / eng), otherwise the first track, or nothing when there are none. */
	@Nullable
	private static CatalogSubtitle pickDefaultSubtitle(@Nullable List<CatalogSubtitle> subtitles) {
		if(subtitles == null || subtitles.isEmpty()) return null;

		for(var subtitle : subtitles) {
			var title = subtitle.getTitle() == null ? "" : subtitle.getTitle().toLowerCase(java.util.Locale.ROOT).trim();

			if(title.equals("en") || title.startsWith("en ") || title.startsWith("en-") || title.startsWith("en_")
					|| title.contains("english") || title.contains("eng")) return subtitle;
		}

		return subtitles.get(0);
	}

	// ---- Audio boost (Android's LoudnessEnhancer on the player's audio session) ----

	@Override
	public void onAudioSessionIdChanged(int audioSessionId) {
		applyBoost();
	}

	public String getBoostLabel() {
		return boostDb == 0 ? "Off" : "+" + boostDb + " dB";
	}

	public void setBoost(int db) {
		boostDb = db;

		try {
			getSharedPreferences("player", MODE_PRIVATE).edit().putInt("audio_boost_db", db).apply();
		} catch(Exception ignored) {}

		applyBoost();
	}

	private void applyBoost() {
		if(enhancer != null) {
			try {
				enhancer.release();
			} catch(Exception ignored) {}

			enhancer = null;
		}

		if(player == null || boostDb <= 0) return;
		var session = player.getAudioSessionId();
		if(session == C.AUDIO_SESSION_ID_UNSET) return;

		try {
			enhancer = new LoudnessEnhancer(session);
			enhancer.setTargetGain(boostDb * 100); // millibels
			enhancer.setEnabled(true);
		} catch(Exception e) {
			Log.e(TAG, "Failed to enable the audio boost", e);
			enhancer = null;
		}
	}

	// ---- Resolution ----

	private static int heightOf(@Nullable String title) {
		if(title == null) return 0;
		var matcher = java.util.regex.Pattern.compile("(\\d{3,4})p").matcher(title);
		return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
	}

	/** Heights (best first) offered by the current stream's own renditions and by the other servers. */
	@NonNull
	public List<Integer> getAvailableHeights() {
		var heights = new java.util.TreeSet<Integer>(java.util.Comparator.reverseOrder());

		for(var group : player.getCurrentTracks().getGroups()) {
			if(group.getType() != C.TRACK_TYPE_VIDEO) continue;

			for(int i = 0; i < group.length; i++) {
				if(group.isTrackSupported(i) && group.getTrackFormat(i).height > 0) heights.add(group.getTrackFormat(i).height);
			}
		}

		var videos = episode != null ? episode.getVideos() : null;

		if(videos != null) {
			for(var other : videos) {
				var height = heightOf(other.getTitle());
				if(height > 0) heights.add(height);
			}
		}

		return new ArrayList<>(heights);
	}

	private String qualityMode = "highest";

	public String getQualityMode() {
		return qualityMode;
	}

	/** @param mode "highest", "moderate" (up to 720p), "saver" (up to 480p), "auto" (adapts to the connection) or "h:&lt;height&gt;" */
	public void setQualityMode(String mode) {
		qualityMode = mode;
		var heights = getAvailableHeights();

		switch(mode) {
			case "highest" -> selectResolution(0);
			case "moderate" -> selectResolution(bestUnder(heights, 720));
			case "saver" -> selectResolution(bestUnder(heights, 480));

			case "auto" -> player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
					.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
					.setForceHighestSupportedBitrate(false)
					.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE)
					.build());

			default -> {
				try { selectResolution(Integer.parseInt(mode.substring(2))); } catch(NumberFormatException ignored) {}
			}
		}
	}

	/** The tallest rendition that is not above the limit, or the smallest one there is. 0 means the stream's own choice. */
	private static int bestUnder(List<Integer> heights, int limit) {
		var best = 0;
		var smallest = Integer.MAX_VALUE;

		for(var height : heights) {
			if(height <= limit && height > best) best = height;
			if(height < smallest) smallest = height;
		}

		return best > 0 ? best : smallest == Integer.MAX_VALUE ? 0 : smallest;
	}

	public void selectResolution(int height) {
		var params = player.getTrackSelectionParameters().buildUpon()
				.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
				.setForceHighestSupportedBitrate(true)
				.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);

		if(height == 0) {
			player.setTrackSelectionParameters(params.build());
			return;
		}

		// The stream itself has this rendition (HLS), just switch to it
		for(var group : player.getCurrentTracks().getGroups()) {
			if(group.getType() != C.TRACK_TYPE_VIDEO) continue;

			for(int i = 0; i < group.length; i++) {
				if(group.isTrackSupported(i) && group.getTrackFormat(i).height == height) {
					params.setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
					player.setTrackSelectionParameters(params.build());
					return;
				}
			}
		}

		player.setTrackSelectionParameters(params.build());

		// Otherwise another server has it. The list is ranked, so the first match is the best one
		var videos = episode != null ? episode.getVideos() : null;
		if(videos == null) return;

		for(var other : videos) {
			if(heightOf(other.getTitle()) == height) {
				if(other == video) return;
				playVideo(other);
				return;
			}
		}
	}

	public static void selectSource(ExtensionProvider source) {
		PlayerActivity.source = source;
	}

	public void selectSubtitles(@Nullable CatalogSubtitle subtitles) {
		MediaItem.SubtitleConfiguration subtitleItem = null;
		externalSubtitleLabel = subtitles != null ? subtitles.getTitle() : null;

		if(subtitles == null) {
			var isEmpty = video.getSubtitles().isEmpty();
			binding.subtitles.setAlpha(isEmpty ? .4f : 1f);
			binding.subtitles.setImageResource(R.drawable.ic_subtitles_outlined);
		} else {
			binding.subtitles.setAlpha(1f);
			binding.subtitles.setImageResource(R.drawable.ic_subtitles_filled);

			var subtitlesUrl = subtitles.getUrl().toLowerCase(java.util.Locale.ROOT);
			var subtitlesMime = MimeTypes.TEXT_VTT;

			if(subtitlesUrl.contains(".srt")) subtitlesMime = MimeTypes.APPLICATION_SUBRIP;
			else if(subtitlesUrl.contains(".ass") || subtitlesUrl.contains(".ssa")) subtitlesMime = MimeTypes.TEXT_SSA;

			subtitleItem = new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitles.getUrl()))
					.setMimeType(subtitlesMime)
					.setLanguage("en")
					.setLabel(subtitles.getTitle())
					.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
					.build();
		}

		var token = ++subtitleToken;
		var config = subtitleItem;
		var reset = !didSelectedVideo;

		if(config == null || MimeTypes.TEXT_SSA.equals(config.mimeType)) {
			startMedia(config, reset);
			return;
		}

		// Text subtitles are downloaded first (a few seconds at most): they are then ready the moment the video starts
		var srt = MimeTypes.APPLICATION_SUBRIP.equals(config.mimeType);
		var url = config.uri.toString();
		var offset = com.biaruuu.anikazu.ui.CaptionPrefs.offsetMs(this);
		var headers = parseHeaders(video.getHeaders());

		new Thread(() -> {
			var file = SubtitleShift.fetch(getApplicationContext(), url, srt, offset, headers);

			runOnUiThread(() -> {
				if(isDestroyed() || token != subtitleToken) return;

				startMedia(file == null ? config : config.buildUpon().setUri(Uri.fromFile(file)).build(), reset);
			});
		}, "subtitle-load").start();
	}

	private int subtitleToken;

	private void startMedia(@Nullable MediaItem.SubtitleConfiguration subtitleItem, boolean resetPosition) {
		if(subtitleItem != null) {
			var item = videoItem.buildUpon()
					.setSubtitleConfigurations(List.of(subtitleItem))
					.build();

			player.setMediaItem(item, resetPosition);
		} else {
			// Don't know why, but the video doesn't start if we don't reset the position
			// And this is happening only at the first playback
			player.setMediaItem(videoItem, resetPosition);
		}

		if(firstPlayback && !autoPlay) {
			// Auto play is off: wait for the person to press play
			holdAutoPlay = true;
			isVideoPaused = true;
			player.pause();
			controller.addLockedUiReason("pause");
		} else player.play();

		firstPlayback = false;
	}

	/**
	 * @param headers Headers in the OkHttp format. Each line looks like {@code Name: value}
	 */
	@NonNull
	private static java.util.Map<String, String> parseHeaders(@Nullable String headers) {
		var result = new java.util.HashMap<String, String>();
		if(headers == null) return result;

		for(var line : headers.split("\\r?\\n")) {
			var index = line.indexOf(':');
			if(index <= 0) continue;

			var name = line.substring(0, index).trim();
			var value = line.substring(index + 1).trim();
			if(!name.isEmpty() && !value.isEmpty()) result.put(name, value);
		}

		return result;
	}

	public void playVideo(@NonNull CatalogVideo video) {
		var url = video.getUrl();

		// Handle torrents
		if(url.startsWith("magnet")) {
			var uri = Uri.parse(url);

			try {
				var intent = new Intent(Intent.ACTION_VIEW);
				intent.setData(uri);
				startActivity(intent);
				finish();
			} catch(ActivityNotFoundException e) {
				new DialogBuilder(this)
						.setTitle("Can't play torrents")
						.setMessage("Sorry, but Anikazu doesn't support torrents playback at this time. You can try installing a third-party torrent player to play this type of file.")
						.setPositiveButton("Ok", dialog -> {
							dialog.dismiss();
							finish();
						})
						.setNeutralButton("Copy link", dialog -> {
							var clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
							var clipData = ClipData.newRawUri(url, uri);
							clipboard.setPrimaryClip(clipData);
						})
						.show();
			}
		}

		// Some servers require a Referer or other headers, otherwise they respond with 403
		httpDataSourceFactory.setDefaultRequestProperties(parseHeaders(video.getHeaders()));

		this.videoItem = new MediaItem.Builder()
				.setUri(url)
				.setMimeType(video.getMimeType())
				.build();

		this.video = video;

		if(page != null && video.getTitle() != null) {
			var title = video.getTitle();
			var audio = title.endsWith("Dub") ? "English Dub" : title.endsWith("Hardsub") ? "Japanese \u2022 English Hardsub" : title.endsWith("Sub") ? "Japanese \u2022 English Sub" : "";
			var duration = episode != null && episode.getMeta() != null ? episode.getMeta().trim() : "";
			var line = new StringBuilder();
			if(!audio.isEmpty()) line.append("\u2022 ").append(audio);
			if(!duration.isEmpty()) line.append(line.length() > 0 ? " \u2022 " : "\u2022 ").append(duration);
			page.episodeMeta.setText(com.biaruuu.anikazu.util.Diamonds.format(line.toString()));
			bindAudioToggle();
		}

		if(episode != null && episode.getVideos() != null) {
			var index = episode.getVideos().indexOf(video);
			if(index >= 0) autoIndex = index;
		}

		// Hardsub streams have the English text in the picture: every text track stays off or it would show twice
		var hardsub = isBurnedIn(video) || serverCaptionsOff();
		burnedIn = hardsub;
		if(hardsub) binding.subtitleView.setCues(java.util.Collections.emptyList());

		// Subtitles are turned on automatically, English tracks are sorted first
		player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
				.setForceHighestSupportedBitrate(true)
				.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE)
				.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, hardsub)
				.setPreferredTextLanguage("en")
				.build());

		selectSubtitles(hardsub ? null : pickDefaultSubtitle(video.getSubtitles()));

		if(video.getSubtitles().isEmpty()) {
			binding.subtitles.setAlpha(.35f);
			setupButton(binding.subtitles, () -> {});
		} else {
			binding.subtitles.setAlpha(.6f);
			setupButton(binding.subtitles, controller::openSubtitlesDialog);
		}

		didSelectedVideo = true;
	}

	private java.util.List<com.biaruuu.anikazu.extensions.support.anivexa.SkipTimes.Segment> segments = java.util.List.of();
	@Nullable private com.biaruuu.anikazu.extensions.support.anivexa.SkipTimes.Segment currentSegment;

	/** "sub" (Japanese audio, English subtitles) unless the viewer chose the English dub. */
	public String audioPreference() {
		return getSharedPreferences("player", MODE_PRIVATE).getString("audio_pref", "sub");
	}

	public void setAudioPreference(String audio) {
		getSharedPreferences("player", MODE_PRIVATE).edit().putString("audio_pref", audio).apply();
	}

	/** The English text is already part of the picture (AnimePahe and other hard subbed servers), so nothing else may draw captions */
	private boolean burnedIn;

	private String serverKey() {
		var title = video == null ? null : video.getTitle();
		return title == null ? null : title.split(" \u2022 ")[0].trim().toLowerCase(java.util.Locale.ROOT);
	}

	private boolean serverCaptionsOff() {
		var key = serverKey();
		return key != null && getSharedPreferences("caption_off", MODE_PRIVATE).getStringSet("servers", java.util.Set.of()).contains(key);
	}

	/**
	 * Turning the captions off on a server is remembered: some servers have the text in the picture and nothing here can tell.
	 * Picking a caption again on that server brings them back.
	 */
	public void rememberCaptionChoice(@Nullable CatalogSubtitle chosen) {
		var key = serverKey();
		if(key == null) return;

		var prefs = getSharedPreferences("caption_off", MODE_PRIVATE);
		var servers = new java.util.HashSet<>(prefs.getStringSet("servers", java.util.Set.of()));
		if(chosen == null) servers.add(key); else servers.remove(key);
		prefs.edit().putStringSet("servers", servers).apply();

		burnedIn = chosen == null || isBurnedIn(video);

		if(chosen != null && !burnedIn && player != null) {
			player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
					.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
		}
	}

	public static boolean isBurnedIn(@NonNull CatalogVideo video) {
		if(isHardsubTitle(video.getTitle())) return true;

		var text = ((video.getTitle() == null ? "" : video.getTitle()) + " " + (video.getUrl() == null ? "" : video.getUrl()))
				.toLowerCase(java.util.Locale.ROOT);

		return text.contains("animepahe") || text.contains("hardsub") || text.contains("kwik")
				|| text.contains("owocdn") || text.contains("uwucdn") || text.contains("nextcdn");
	}

	public static boolean isHardsubTitle(@Nullable String title) {
		return title != null && title.endsWith("Hardsub");
	}

	public static boolean isDubTitle(@Nullable String title) {
		return title != null && title.endsWith("Dub");
	}

	/** The first (best) video of the preferred audio that the connection can carry. Falls back to the other audio. */
	private int pickForNetwork(java.util.List<CatalogVideo> videos) {
		var wantDub = "dub".equals(audioPreference());
		var anyWanted = false;

		for(var video : videos) {
			if(isDubTitle(video.getTitle()) == wantDub) {
				anyWanted = true;
				break;
			}
		}

		if(!anyWanted) wantDub = !wantDub;

		var first = -1;

		for(int i = 0; i < videos.size(); i++) {
			if(isDubTitle(videos.get(i).getTitle()) == wantDub) {
				first = i;
				break;
			}
		}

		if(first < 0) return 0;

		try {
			var manager = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
			var caps = manager.getNetworkCapabilities(manager.getActiveNetwork());
			if(caps == null) return first;

			var kbps = caps.getLinkDownstreamBandwidthKbps();
			if(kbps <= 0) return first;

			for(int i = first; i < videos.size(); i++) {
				if(isDubTitle(videos.get(i).getTitle()) != wantDub) continue;

				var height = heightOf(videos.get(i).getTitle());
				var needed = height >= 2160 ? 16000 : height >= 1440 ? 9000 : height >= 1080 ? 4500 : height >= 720 ? 2500 : height >= 480 ? 1200 : 0;
				if(kbps >= needed) return i;
			}
		} catch(Exception ignored) {}

		return first;
	}

	private boolean skipRequested;

	private void loadSkipTimes() {
		// Needs the real length of the video to check that the times belong to this cut
		if(skipRequested) return;
		var seconds = player.getDuration() > 0 ? player.getDuration() / 1000.0 : 0;
		if(seconds <= 0) return;
		skipRequested = true;

		var url = episode != null ? episode.getUrl() : null;
		var parts = url != null ? url.split(":") : new String[0];
		if(parts.length != 3 || !"auto".equals(parts[0])) return;

		new Thread(() -> {
			try {
				var found = com.biaruuu.anikazu.extensions.support.anivexa.SkipTimes.fetch(this, parts[1], Integer.parseInt(parts[2]), seconds);
				if(!isDestroyed()) runOnUiThread(() -> { segments = found; applySegmentMarkers(); });
			} catch(Exception ignored) {}
		}, "skip-times").start();
	}

	/** Breaks in the seek bar around intro / outro, like YouTube chapters. */
	private void applySegmentMarkers() {
		var duration = player != null ? player.getDuration() : C.TIME_UNSET;

		if(segments.isEmpty() || duration == C.TIME_UNSET || duration <= 0) {
			binding.slider.setAdGroupTimesMs(null, null, 0);
			return;
		}

		var times = new long[segments.size() * 2];
		var played = new boolean[times.length];
		var count = 0;

		for(var segment : segments) {
			var start = (long) (segment.start() * 1000);
			var end = (long) (segment.end() * 1000);
			if(start > 500 && start < duration) times[count++] = start;
			if(end > 500 && end < duration - 500) times[count++] = end;
		}

		binding.slider.setAdGroupTimesMs(times, played, count);
	}

	/** Captions sit at the bottom, and step up while the controls are showing. */
	public void liftSubtitles(boolean controlsShown) {
		// Captions stay exactly where they are, tapping the player no longer moves them
		binding.subtitleView.animate().cancel();
		binding.subtitleView.setTranslationY(0);
	}

	private void updateSkipButton() {
		if(segments.isEmpty() || player == null) return;
		var position = player.getCurrentPosition() / 1000.0;
		com.biaruuu.anikazu.extensions.support.anivexa.SkipTimes.Segment active = null;

		for(var segment : segments) {
			if(position >= segment.start() - 0.5 && position < segment.end() - 1) {
				active = segment;
				break;
			}
		}

		if(active == currentSegment) return;
		currentSegment = active;

		// Auto skip: jump over the intro / outro once, without showing the button
		if(active != null && autoSkip && autoSkipped.add(active)) {
			binding.skipSegment.setVisibility(View.GONE);
			binding.skipSegment.performClick();
			return;
		}

		if(active == null) binding.skipSegment.setVisibility(View.GONE);
		else {
			binding.skipSegment.setText(active.label());
			binding.skipSegment.setVisibility(View.VISIBLE);
		}
	}

	private void loadData() {
		onPlaybackStateChanged(Player.STATE_BUFFERING);
		var intent = getIntent();

		this.episodes = intent.getParcelableArrayListExtra("episodes");
		this.seriesTitle = intent.getStringExtra("series");
		this.globalId = intent.getStringExtra("global_id");
		this.seriesArt = intent.getStringExtra("series_art");

		var rating = intent.getStringExtra("series_rating");
		page.episodeFormat.setText(rating == null ? "" : rating);
		page.episodeFormat.setVisibility(rating == null ? View.GONE : View.VISIBLE);

		var first = intent.<CatalogEpisode>getParcelableExtra("episode");

		if(first != null) startEpisode(first);
		else {
			toast("External videos are not supported yet");
			finish();
		}
	}

	/** Loads an episode's servers and shows its details. Also used for "Next Episode". */
	private void startEpisode(@NonNull CatalogEpisode next) {
		this.episode = next;

		autoIndex = 0;
		autoSkipped.clear();
		skipRequested = false;
		segments = java.util.List.of();
		binding.slider.setAdGroupTimesMs(null, null, 0);
		currentSegment = null;
		binding.skipSegment.setVisibility(View.GONE);

		binding.title.setText(episode.getTitle());
		bindPageDetails();
		rememberEpisode();

		source.getVideos(episode, new ExtensionProvider.ResponseCallback<>() {
			@Override
			public void onSuccess(List<CatalogVideo> catalogVideos) {
				if(isDestroyed()) return;

				runOnUiThread(() -> {
					episode.setVideos(catalogVideos);

					// The best server is already first, unless the connection is too slow for its resolution
					autoIndex = pickForNetwork(catalogVideos);
					playVideo(catalogVideos.get(autoIndex));
				});
			}

			@Override
			public void onFailure(Throwable throwable) {
				if(isDestroyed()) return;

				var error = new ExceptionDescriptor(throwable);
				Log.e(TAG, "Failed to load videos list!", throwable);

				toast(error.getTitle(PlayerActivity.this), 1);
				finish();
			}
		});
	}

	/** The Library keeps track of the last episode, also when it was reached through "Next Episode". */
	private void rememberEpisode() {
		if(globalId == null || episode == null) return;
		var number = episode.getNumber();
		var id = globalId;

		new Thread(() -> {
			try {
				var dao = com.biaruuu.anikazu.app.AweryApp.getDatabase().getMediaProgressDao();
				var progress = dao.get(id);
				if(progress == null) return;

				progress.lastEpisode = number;
				dao.insert(progress);
			} catch(Exception ignored) {}
		}, "player-remember").start();
	}

	// ---------------------------------------------------------------- page (portrait) / fullscreen (landscape)

	private boolean isFullscreen() {
		return getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
	}

	private int dp(int value) {
		return (int) android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
	}

	private static String cleanTitle(@Nullable String title) {
		return title == null ? "" : title.trim().replaceFirst("^\\d+[.:)\\s-]+\\s*", "");
	}

	private void setupPage() {
		page.allEpisodes.setOnClickListener(v -> finish());

		// Sub (Japanese) or English dub, remembered for the next episodes
		page.audioToggle.addOnButtonCheckedListener((group, id, checked) -> {
			if(!checked || updatingAudio || episode == null || episode.getVideos() == null || episode.getVideos().isEmpty()) return;

			setAudioPreference(id == com.biaruuu.anikazu.R.id.audio_dub ? "dub" : "sub");
			var videos = episode.getVideos();
			playVideo(videos.get(pickForNetwork(videos)));
		});
		page.episodeDownload.setOnClickListener(v -> com.biaruuu.anikazu.util.Toasts.info(this, "Download is coming soon"));

		page.episodeMore.setOnClickListener(v -> {
			var menu = new android.widget.PopupMenu(this, v);
			menu.getMenu().add(0, 0, 0, "Share");

			menu.setOnMenuItemClickListener(item -> {
				var text = (seriesTitle == null ? "" : seriesTitle + " - ") + (episode != null ? episode.getTitle() : "");
				startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null));
				return true;
			});

			menu.show();
		});

		setupButton(binding.fullscreen, () -> {
			var toLandscape = !isFullscreen();
			setRequestedOrientation(toLandscape
					? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
					: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);

			// Stays locked while in fullscreen, otherwise the sensor would drop it straight back to portrait
			if(!toLandscape) releaseOrientationLock();
		});

		getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				// Fullscreen goes back to the page first
				if(isFullscreen()) {
					setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
					releaseOrientationLock();
				} else finish();
			}
		});

		applyLayoutForOrientation();
	}

	/** After leaving fullscreen, the player follows the sensor again. */
	private void releaseOrientationLock() {
		runDelayed(() -> {
			if(!isDestroyed() && !isFullscreen()) setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
		}, 1500);
	}

	/** Shows which audios this episode has and which one is playing. */
	private void bindAudioToggle() {
		if(page == null || episode == null) return;

		var videos = episode.getVideos();
		var hasSub = false;
		var hasDub = false;

		if(videos != null) {
			for(var item : videos) {
				if(isDubTitle(item.getTitle())) hasDub = true;
				else hasSub = true;
			}
		}

		page.audioToggle.setVisibility(hasSub || hasDub ? View.VISIBLE : View.GONE);
		page.audioSub.setEnabled(hasSub);
		page.audioDub.setEnabled(hasDub);

		var dub = video != null ? isDubTitle(video.getTitle()) : "dub".equals(audioPreference());

		updatingAudio = true;
		page.audioToggle.check(dub ? com.biaruuu.anikazu.R.id.audio_dub : com.biaruuu.anikazu.R.id.audio_sub);
		updatingAudio = false;
	}

	private void bindPageDetails() {
		if(page == null || episode == null) return;

		page.episodeSeries.setText(seriesTitle == null ? "" : seriesTitle);
		page.episodeSeries.setVisibility(seriesTitle == null ? View.GONE : View.VISIBLE);

		var name = cleanTitle(episode.getTitle());
		page.episodeTitle.setText("E" + (int) episode.getNumber() + (name.isEmpty() ? "" : " - " + name));

		var description = episode.getDescription();
		page.episodeDescription.setText(description == null ? ""
				: android.text.Html.fromHtml(description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim());
		page.episodeDescription.setVisibility(page.episodeDescription.getText().length() == 0 ? View.GONE : View.VISIBLE);

		var meta = new StringBuilder();
		if(episode.getMeta() != null && !episode.getMeta().isBlank()) meta.append("\u2022 ").append(episode.getMeta().trim());
		page.episodeMeta.setText(com.biaruuu.anikazu.util.Diamonds.format(meta.toString()));

		// The next one in the list
		CatalogEpisode following = null;

		if(episodes != null) {
			for(var candidate : episodes) {
				if(candidate.getNumber() > episode.getNumber()
						&& (following == null || candidate.getNumber() < following.getNumber())) following = candidate;
			}
		}

		nextEpisode = following;

		if(following == null) {
			page.nextSection.setVisibility(View.GONE);
			return;
		}

		var target = following;
		page.nextSection.setVisibility(View.VISIBLE);
		page.nextTitle.setText((int) target.getNumber() + ". " + cleanTitle(target.getTitle()));

		var duration = target.getMeta() == null ? "" : target.getMeta().trim();
		page.nextDuration.setText(duration);
		page.nextDuration.setVisibility(duration.isEmpty() ? View.GONE : View.VISIBLE);

		var art = target.getBanner() != null ? target.getBanner() : seriesArt;
		if(art != null) Glide.with(page.nextArt).load(art).into(page.nextArt);
		else page.nextArt.setImageDrawable(null);

		page.nextCard.setOnClickListener(v -> {
			if(player != null) player.stop();
			startEpisode(target);
		});
	}

	/** Portrait: the video on a 16:9 stage with the details below. Landscape: the video fills the screen. */
	private void applyLayoutForOrientation() {
		if(page == null) return;

		var landscape = isFullscreen();
		var controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
		controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

		if(landscape) controller.hide(UI_INSETS);
		else {
			controller.show(UI_INSETS);
			controller.setAppearanceLightStatusBars(false);
		}

		page.detailsPanel.setVisibility(landscape ? View.GONE : View.VISIBLE);

		var params = page.playerHolder.getLayoutParams();
		params.height = landscape ? ViewGroup.LayoutParams.MATCH_PARENT : (int) (getResources().getDisplayMetrics().widthPixels * 9f / 16f);
		page.playerHolder.setLayoutParams(params);

		page.getRoot().setBackgroundColor(landscape ? Color.BLACK : Color.BLACK);

		// Smaller controls on the small stage
		resizeControl(binding.pause, landscape ? 76 : 56, landscape ? 19 : 14);
		resizeControl(binding.seekBack, landscape ? 56 : 44, 0);
		resizeControl(binding.seekForward, landscape ? 56 : 44, 0);
		binding.fullscreen.setImageResource(landscape ? R.drawable.ic_close_fullscreen : R.drawable.ic_open_in_full);

		applyInsets();
	}

	private boolean controlsLocked;
	private String lastClock = "", lastAudioLabel = "", lastQualityLabel = "";

	/** Lock, back and forward 10 seconds, and the Version / Captions / Episodes / Quality row. */
	private void setupWatchControls() {
		setupButton(binding.seekBack, () -> player.seekTo(Math.max(0, player.getCurrentPosition() - 10_000)));

		setupButton(binding.seekForward, () -> {
			var duration = player.getDuration();
			var target = player.getCurrentPosition() + 10_000;
			player.seekTo(duration > 0 ? Math.min(target, duration) : target);
		});

		setupButton(binding.lock, () -> setControlsLocked(!controlsLocked));
		setupButton(binding.next, () -> {
			if(nextEpisode == null) return;
			if(player != null) player.stop();
			startEpisode(nextEpisode);
		});

		setupButton(binding.audioLabel, () -> controller.openQualityDialog(false));
		setupButton(binding.qualityLabel, controller::openResolutionDialog);

		// Episodes: leave fullscreen first, then the page's own list of episodes
		setupButton(binding.episodesLabel, () -> {
			if(isFullscreen()) {
				binding.fullscreen.performClick();
			} else {
				finish();
			}
		});
	}

	/** Locked: only the lock button stays, so a touch in your pocket or from a child can't skip or change anything. */
	private void setControlsLocked(boolean locked) {
		controlsLocked = locked;
		var state = locked ? View.GONE : View.VISIBLE;

		for(var view : new View[] { binding.topBar, binding.centerControls, binding.bottomControls, binding.slider, binding.bottomActions }) {
			view.setVisibility(state);
		}

		binding.lock.setImageResource(locked ? R.drawable.ic_lock_filled : R.drawable.ic_lock_open_filled);
		binding.lock.setContentDescription(locked ? "Unlock controls" : "Lock controls");
	}

	/** Clock with battery, the Version and Quality labels and the next button. Only touches a view when its text changed. */
	private void updateStatusBar() {
		var clock = android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date());
		var battery = getSystemService(android.os.BatteryManager.class);

		if(battery != null) {
			var level = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
			if(level > 0) clock += " \u00b7 " + level + "%";
		}

		if(!clock.equals(lastClock)) {
			lastClock = clock;
			binding.clock.setText(clock);
		}

		var audio = video == null ? "Version" : isDubTitle(video.getTitle()) ? "Dubbed" : "Subbed";

		if(!audio.equals(lastAudioLabel)) {
			lastAudioLabel = audio;
			binding.audioLabel.setText(audio);
		}

		var mode = getQualityMode();
		var quality = switch(mode) {
			case "highest" -> "Highest";
			case "moderate" -> "Moderate";
			case "saver" -> "Data Saver";
			case "auto" -> "Auto";
			default -> mode.startsWith("h:") ? mode.substring(2) + "P" : "Quality";
		};

		if(!quality.equals(lastQualityLabel)) {
			lastQualityLabel = quality;
			binding.qualityLabel.setText(quality);
		}

		binding.next.setAlpha(nextEpisode != null ? 1f : .4f);
	}

	private void resizeControl(@NonNull View view, int sizeDp, int paddingDp) {
		var params = view.getLayoutParams();
		params.width = dp(sizeDp);
		params.height = dp(sizeDp);
		view.setLayoutParams(params);
		view.setPadding(dp(paddingDp), dp(paddingDp), dp(paddingDp), dp(paddingDp));
	}

	private void applyInsets() {
		if(page == null) return;
		var landscape = isFullscreen();

		if(lastInsets == null) return;

		if(landscape) {
			page.getRoot().setPadding(0, 0, 0, 0);
			ViewUtil.setLeftMargin(binding.exit, lastInsets.left);
			ViewUtil.setLeftMargin(binding.slider, lastInsets.left);
			ViewUtil.setLeftMargin(binding.bottomControls, lastInsets.left);
			ViewUtil.setBottomMargin(binding.slider, lastInsets.bottom);
		} else {
			// Below the status bar, the list of details leaves room for the navigation bar
			page.getRoot().setPadding(lastInsets.left, lastInsets.top, lastInsets.right, 0);
			page.detailsPanel.setPadding(0, 0, 0, lastInsets.bottom + dp(16));
			ViewUtil.setLeftMargin(binding.exit, 0);
			ViewUtil.setLeftMargin(binding.slider, 0);
			ViewUtil.setLeftMargin(binding.bottomControls, 0);
			ViewUtil.setBottomMargin(binding.slider, 0);
		}
	}

	@Override
	public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
		super.onConfigurationChanged(newConfig);
		applyLayoutForOrientation();
	}

	private void setupPip() {
		if((Build.VERSION.SDK_INT < Build.VERSION_CODES.O) ||
				(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))) {
			binding.pip.setVisibility(View.GONE);
			return;
		}

		var pipParams = new PictureInPictureParams.Builder();

		setupButton(binding.pip, () -> {
			var format = player.getVideoFormat();

			if(format != null) {
				var ratio = new Rational(format.width, format.height);
				pipParams.setAspectRatio(ratio);
			}

			enterPictureInPictureMode(pipParams.build());
		});
	}

	@Override
	public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode) {
		super.onPictureInPictureModeChanged(isInPictureInPictureMode);

		var uiVisibility = isInPictureInPictureMode ? View.GONE : View.VISIBLE;
		binding.uiOverlay.setVisibility(uiVisibility);
		binding.darkOverlay.setVisibility(uiVisibility);

		player.play();
	}

	@SuppressLint("ClickableViewAccessibility")
	private void setupButton(@NonNull View view, Runnable clickListener) {
		buttons.add(view);

		view.setOnClickListener(v -> {
			if(!areButtonsClickable) {
				return;
			}

			controller.showUiTemporarily();
			clickListener.run();
		});
	}

	public void setButtonsClickability(boolean isClickable) {
		this.areButtonsClickable = isClickable;
		binding.slider.setEnabled(isClickable);

		for(var view : buttons) {
			view.setClickable(isClickable);
		}
	}

	@Override
	public void onPlaybackStateChanged(int playbackState) {
		switch(playbackState) {
			case Player.STATE_READY -> {
				isVideoBuffering = false;

				binding.slider.setDuration(player.getDuration());
				applySegmentMarkers();
				loadSkipTimes();

				binding.loadingCircle.setVisibility(View.GONE);
				binding.pause.setVisibility(View.VISIBLE);
			}

			case Player.STATE_BUFFERING -> {
				isVideoBuffering = true;

				binding.loadingCircle.setVisibility(View.VISIBLE);
				binding.pause.setVisibility(View.INVISIBLE);
			}

			case Player.STATE_ENDED -> {
				if(!didSelectedVideo) return;

				// A stream that "ends" at once or far from its end is a broken or placeholder file. It must not
				// jump to the next episode, the next server is tried instead
				var duration = player.getDuration();
				var position = player.getCurrentPosition();
				var genuine = duration != C.TIME_UNSET && duration >= 60_000 && position >= duration - 15_000;

				if(!genuine) {
					var servers = episode != null ? episode.getVideos() : null;

					if(servers != null && autoIndex + 1 < servers.size()) {
						autoIndex++;
						didSelectedVideo = false;
						playVideo(servers.get(autoIndex));
						player.prepare();
					}

					return;
				}

				if(autoNext && nextEpisode != null) startEpisode(nextEpisode);
				else if(nextEpisode == null) finish();
			}

			case Player.STATE_IDLE -> {}
		}
	}

	@Override
	public void onPlayerError(@NonNull PlaybackException e) {
		Log.e(TAG, "Player error has occurred", e);

		toast(switch(e.errorCode) {
			case PlaybackException.ERROR_CODE_TIMEOUT -> "Connection timeout has occurred, please try again later";
			case PlaybackException.ERROR_CODE_DECODING_FAILED -> "Video decoding failed, please try again later";
			case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Video not found, please try again later";

			case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
					PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
					"Connection error has occurred, please try again later";

			default -> "Unknown error has occurred, please try again later";
		}, 1);

		// Quietly move to the next best server before bothering the user
		var videos = episode != null ? episode.getVideos() : null;

		if(videos != null && autoIndex + 1 < videos.size()) {
			autoIndex++;
			toast("Switching to another server...", 0);
			didSelectedVideo = false;
			playVideo(videos.get(autoIndex));
			player.prepare();
			return;
		}

		// Servers are never shown to the user, only resolutions
		toast("This episode could not be played right now, please try again later", 1);
		finish();
	}

	@Override
	protected void onStart() {
		super.onStart();
		player.prepare();
		if(!holdAutoPlay) player.play();

		AweryApp.addOnBackPressedListener(this, this::finish);
	}

	@Override
	protected void onResume() {
		// Applied again every time the player comes back, so a change in Settings is never missed
		com.biaruuu.anikazu.ui.CaptionPrefs.apply(this, binding.subtitleView, 1f);
		super.onResume();

		if(!isVideoPaused) {
			player.play();
		}

		controller.showUiTemporarily();
	}

	@Override
	protected void onPause() {
		super.onPause();
		player.pause();
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();

		if(enhancer != null) {
			try {
				enhancer.release();
			} catch(Exception ignored) {}

			enhancer = null;
		}

		player.stop();
		player.release();
		//session.release();

		player = null;
		source = null;
	}

	private void applyFullscreen() {
		ViewUtil.setOnApplyInsetsListener(getWindow().getDecorView(), insets -> {
			lastInsets = insets.getInsets(UI_INSETS);
			applyInsets();
		});
	}

	public enum GesturesMode {
		VOLUME_BRIGHTNESS, DISABLED
	}
}