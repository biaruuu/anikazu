package com.mrboomdev.awery.extensions.support.anivexa;

import static com.mrboomdev.awery.app.AweryLifecycle.getAnyContext;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.mrboomdev.awery.R;
import com.mrboomdev.awery.extensions.Extension;
import com.mrboomdev.awery.extensions.ExtensionProvider;
import com.mrboomdev.awery.extensions.ExtensionsManager;
import com.mrboomdev.awery.extensions.data.CatalogEpisode;
import com.mrboomdev.awery.extensions.data.CatalogMedia;
import com.mrboomdev.awery.extensions.data.CatalogSearchResults;
import com.mrboomdev.awery.extensions.data.CatalogSubtitle;
import com.mrboomdev.awery.extensions.data.CatalogVideo;
import com.mrboomdev.awery.extensions.support.anilist.AnilistProvider;
import com.mrboomdev.awery.sdk.data.CatalogFilter;
import com.mrboomdev.awery.util.exceptions.ZeroResultsException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * One built-in streaming site in one language (Sub or Dub). Everything is scraped by the app itself,
 * so no server and no extension is required. Titles are matched using an AniList id.
 */
public class AnivexaProvider extends ExtensionProvider {
	private static final List<Integer> FEATURES = List.of(FEATURE_MEDIA_WATCH, FEATURE_MEDIA_SEARCH);
	private static final String URL_PREFIX = "native";
	private final StreamSource source;
	private final String audio;

	AnivexaProvider(ExtensionsManager manager, Extension extension, StreamSource source, String audio) {
		super(manager, extension);
		this.source = source;
		this.audio = audio;
	}

	@Override
	public Collection<Integer> getFeatures() {
		return FEATURES;
	}

	@Override
	public String getId() {
		return "anivexa:" + source.getKey() + ":" + audio;
	}

	@Override
	public String getName() {
		return source.getTitle() + " (" + ("sub".equals(audio) ? "Sub" : "Dub") + ")";
	}

	/**
	 * Used only for manual searching. AniList is the catalog, the sites are matched to it by an id.
	 */
	@Override
	public void searchMedia(
			Context context,
			@Nullable List<CatalogFilter> filters,
			@NonNull ResponseCallback<CatalogSearchResults<? extends CatalogMedia>> callback
	) {
		AnilistProvider.getInstance().searchMedia(context, filters, callback);
	}

	@Override
	public void getEpisodes(int page, @NonNull CatalogMedia media, @NonNull ResponseCallback<List<? extends CatalogEpisode>> callback) {
		var anilistId = media.getId("anilist");

		if(anilistId == null) {
			callback.onFailure(new ZeroResultsException("No anilist id found!", R.string.no_episodes_found));
			return;
		}

		new Thread(() -> {
			try {
				var context = getAnyContext();
				var episodes = source.getEpisodes(context, AniMedia.load(context, anilistId), audio);
				var result = new ArrayList<CatalogEpisode>(episodes.size());

				for(var episode : episodes) {
					result.add(new CatalogEpisode(
							episode.title(),
							URL_PREFIX + ":" + source.getKey() + ":" + audio + ":" + anilistId + ":" + episode.number(),
							episode.image(), null, 0, episode.number()));
				}

				if(result.isEmpty()) {
					callback.onFailure(new ZeroResultsException("No episodes found", R.string.no_episodes_found));
					return;
				}

				callback.onSuccess(result);
			} catch(Throwable t) {
				callback.onFailure(t);
			}
		}, "Anivexa-episodes").start();
	}

	@Override
	public void getVideos(@NonNull CatalogEpisode episode, @NonNull ResponseCallback<List<CatalogVideo>> callback) {
		var parts = episode.getUrl() != null ? episode.getUrl().split(":") : new String[0];

		if(parts.length != 5 || !URL_PREFIX.equals(parts[0])) {
			callback.onFailure(new ZeroResultsException("Episode has no source", R.string.nothing_found));
			return;
		}

		new Thread(() -> {
			try {
				var context = getAnyContext();
				var anilistId = parts[3];
				var streams = source.getStreams(context, AniMedia.load(context, anilistId), audio, Integer.parseInt(parts[4]));
				var videos = new ArrayList<CatalogVideo>(streams.size());

				for(var stream : streams) {
					var headers = new StringBuilder();

					for(var header : stream.headers().entrySet()) {
						headers.append(header.getKey()).append(": ").append(header.getValue()).append('\n');
					}

					var subtitles = new ArrayList<CatalogSubtitle>();

					for(var subtitle : stream.subtitles()) {
						subtitles.add(new CatalogSubtitle(subtitle.title(), subtitle.url()));
					}

					var video = new CatalogVideo(stream.title(), stream.url(), headers.toString(), subtitles);
					video.setMimeType("hls".equals(stream.type()) ? "application/x-mpegURL" : null);
					videos.add(video);
				}

				if(videos.isEmpty()) {
					callback.onFailure(new ZeroResultsException("No playable streams", R.string.nothing_found));
					return;
				}

				callback.onSuccess(videos);
			} catch(Throwable t) {
				callback.onFailure(t);
			}
		}, "Anivexa-videos").start();
	}
}
