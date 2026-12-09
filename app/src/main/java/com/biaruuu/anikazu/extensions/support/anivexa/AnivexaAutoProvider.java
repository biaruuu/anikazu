package com.biaruuu.anikazu.extensions.support.anivexa;

import static com.biaruuu.anikazu.app.AweryLifecycle.getAnyContext;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.extensions.Extension;
import com.biaruuu.anikazu.extensions.ExtensionProvider;
import com.biaruuu.anikazu.extensions.ExtensionsManager;
import com.biaruuu.anikazu.extensions.data.CatalogEpisode;
import com.biaruuu.anikazu.extensions.data.CatalogMedia;
import com.biaruuu.anikazu.extensions.data.CatalogSearchResults;
import com.biaruuu.anikazu.extensions.data.CatalogSubtitle;
import com.biaruuu.anikazu.extensions.data.CatalogVideo;
import com.biaruuu.anikazu.extensions.support.anilist.AnilistProvider;
import com.biaruuu.anikazu.sdk.data.CatalogFilter;
import com.biaruuu.anikazu.util.exceptions.ZeroResultsException;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The only streaming "server" the user sees. It asks every built-in site at once, checks which streams
 * really work, ranks them (best quality first, subbed before dubbed) and prefetches subtitles.
 * The first video in the returned list is the one that should be played, the rest are fallbacks.
 */
public class AnivexaAutoProvider extends ExtensionProvider {
	public static final String ID = "anivexa:auto";
	private static final List<Integer> FEATURES = List.of(FEATURE_MEDIA_WATCH, FEATURE_MEDIA_SEARCH);
	private static final String URL_PREFIX = "auto";
	private static final Pattern HEIGHT = Pattern.compile("(\\d{3,4})\\s*p", Pattern.CASE_INSENSITIVE);
	private static final Pattern RESOLUTION = Pattern.compile("RESOLUTION=\\d+x(\\d+)");
	private static final long DEADLINE_MS = 32_000, GRACE_MS = 3_000;
	private static final long CACHE_MS = 4 * 60_000;
	private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();

	private record Cached(long time, List<CatalogVideo> videos) {}

	private static final class Candidate {
		final StreamSource source;
		final String audio;
		final StreamSource.Stream stream;
		int height = 0;
		boolean hls;
		long latency = 1500;

		Candidate(StreamSource source, String audio, StreamSource.Stream stream) {
			this.source = source;
			this.audio = audio;
			this.stream = stream;
		}
	}

	AnivexaAutoProvider(ExtensionsManager manager, Extension extension) {
		super(manager, extension);
	}

	@Override
	public Collection<Integer> getFeatures() {
		return FEATURES;
	}

	@Override
	public String getId() {
		return ID;
	}

	@Override
	public String getName() {
		return "Automatic";
	}

	@Override
	public void searchMedia(
			Context context,
			@Nullable List<CatalogFilter> filters,
			@NonNull ResponseCallback<CatalogSearchResults<? extends CatalogMedia>> callback
	) {
		AnilistProvider.getInstance().searchMedia(context, filters, callback);
	}

	// ------------------------------------------------------------------ episodes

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
				var info = AniMedia.load(context, anilistId);

				// The list comes from AniList's schedule plus episode metadata, so it is there at once.
				// Streams are only looked up when an episode is played.
				int count = 0;
				if(info.nextEpisode > 0) count = info.nextEpisode - 1;
				else if(info.episodes > 0 && !"NOT_YET_RELEASED".equals(info.status)) count = info.episodes;
				if(count > 0 && info.episodes > 0) count = Math.min(count, info.episodes);

				if(count > 0) {
					var meta = EpisodeMeta.load(context, info);
					var listed = new ArrayList<CatalogEpisode>(count);

					for(int number = 1; number <= count; number++) {
						var item = meta.get(number);
						var title = item != null && item.title() != null ? number + ". " + item.title() : "Episode " + number;
						var image = item != null ? item.image() : null;
						var overview = item != null ? item.overview() : null;
						var minutes = item != null && item.minutes() > 0 ? item.minutes() : info.duration;
						var air = item != null ? item.airMillis() : 0L;

						var episode = new CatalogEpisode(title, URL_PREFIX + ":" + anilistId + ":" + number, image, overview, air, number);
						episode.setMeta(minutes > 0 ? minutes + "m" : null);
						listed.add(episode);
					}

					callback.onSuccess(listed);

					// The episode that will most likely be played next: where you left off, or the first one
					try {
						var progress = com.biaruuu.anikazu.app.AweryApp.getDatabase().getMediaProgressDao().get(media.globalId);
						int next = progress != null && progress.lastEpisode != null && progress.lastEpisode >= 1 ? (int) (float) progress.lastEpisode : 1;
						prefetch(anilistId, Math.min(next, count));
					} catch(Throwable ignored) {}

					return;
				}

				var pool = Executors.newFixedThreadPool(6);

				try {
					var jikan = pool.submit(() -> jikanTitles(context, info));
					var service = new ExecutorCompletionService<List<StreamSource.Episode>>(pool);
					int tasks = 0;

					for(var audio : List.of("sub", "dub")) {
						for(var source : AnivexaManager.sources()) {
							if(!source.supports(audio)) continue;
							tasks++;
							service.submit(() -> source.getEpisodes(context, info, audio));
						}
					}

					// number -> episode. The first site that knows an episode provides its image and title
					var merged = new java.util.TreeMap<Integer, StreamSource.Episode>();
					var end = System.currentTimeMillis() + DEADLINE_MS;

					for(int i = 0; i < tasks; i++) {
						var left = end - System.currentTimeMillis();
						if(left <= 0) break;

						var future = service.poll(left, TimeUnit.MILLISECONDS);
						if(future == null) break;

						try {
							for(var episode : future.get()) {
								var old = merged.get(episode.number());
								if(old == null || (old.image() == null && episode.image() != null)) merged.put(episode.number(), episode);
							}
						} catch(Exception ignored) {}
					}

					// AniList knows how many episodes the season has, ignore anything beyond that
					// (a site matched a wrong season). While airing, the count is unreliable so only cap finished titles.
					if(info.episodes > 0 && !"RELEASING".equals(info.status)) {
						merged.keySet().removeIf(number -> number > info.episodes);
					}

					Map<Integer, String> names = Map.of();

					try {
						names = jikan.get(6, TimeUnit.SECONDS);
					} catch(Exception ignored) {}

					var result = new ArrayList<CatalogEpisode>(merged.size());

					for(var episode : merged.values()) {
						var name = names.get(episode.number());
						var title = name != null ? "Episode " + episode.number() + ": " + name : episode.title();
						if(title == null || title.isBlank()) title = "Episode " + episode.number();

						result.add(new CatalogEpisode(title,
								URL_PREFIX + ":" + anilistId + ":" + episode.number(),
								episode.image(), null, 0, episode.number()));
					}

					if(result.isEmpty()) {
						callback.onFailure(new ZeroResultsException("No episodes found", R.string.no_episodes_found));
						return;
					}

					callback.onSuccess(result);
				} finally {
					pool.shutdownNow();
				}
			} catch(Throwable t) {
				callback.onFailure(t);
			}
		}, "Anivexa-auto-episodes").start();
	}

	/** Episode names from MyAnimeList (Jikan). Optional, an empty map when anything goes wrong. */
	private static Map<Integer, String> jikanTitles(Context context, AniMedia info) {
		var names = new LinkedHashMap<Integer, String>();
		if(info.idMal == null) return names;

		try {
			for(int page = 1; page <= 6; page++) {
				var json = new JSONObject(Net.get(context, "https://api.jikan.moe/v4/anime/" + info.idMal + "/episodes?page=" + page));
				var data = json.optJSONArray("data");

				for(int i = 0; data != null && i < data.length(); i++) {
					var item = data.getJSONObject(i);
					var title = item.isNull("title") ? "" : item.optString("title").trim();

					if(!title.isEmpty() && !title.matches("(?i)episode\\s*\\d+")) names.put(item.optInt("mal_id"), title);
				}

				var pagination = json.optJSONObject("pagination");
				if(pagination == null || !pagination.optBoolean("has_next_page")) break;
				Thread.sleep(400);
			}
		} catch(Exception ignored) {}

		return names;
	}

	// ------------------------------------------------------------------ videos

	@Override
	public void getVideos(@NonNull CatalogEpisode episode, @NonNull ResponseCallback<List<CatalogVideo>> callback) {
		var parts = episode.getUrl() != null ? episode.getUrl().split(":") : new String[0];

		if(parts.length != 3 || !URL_PREFIX.equals(parts[0])) {
			callback.onFailure(new ZeroResultsException("Episode has no source", R.string.nothing_found));
			return;
		}

		var key = parts[1] + ":" + parts[2];
		var cached = CACHE.get(key);

		if(cached != null && System.currentTimeMillis() - cached.time() < CACHE_MS) {
			callback.onSuccess(cached.videos());
			return;
		}

		new Thread(() -> {
			try {
				var videos = lookup(key, getAnyContext(), parts[1], Integer.parseInt(parts[2]));

				if(videos.isEmpty()) {
					callback.onFailure(new ZeroResultsException("No playable streams", R.string.nothing_found));
					return;
				}

				callback.onSuccess(videos);
			} catch(Throwable t) {
				callback.onFailure(t instanceof java.util.concurrent.ExecutionException && t.getCause() != null ? t.getCause() : t);
			}
		}, "Anivexa-auto-videos").start();
	}

	private static final Map<String, java.util.concurrent.CompletableFuture<List<CatalogVideo>>> RUNNING = new ConcurrentHashMap<>();

	/** One lookup per episode at a time. A click while a prefetch is running just joins it. */
	private List<CatalogVideo> lookup(String key, Context context, String anilistId, int number) throws Exception {
		var cached = CACHE.get(key);
		if(cached != null && System.currentTimeMillis() - cached.time() < CACHE_MS) return cached.videos();

		var mine = new java.util.concurrent.CompletableFuture<List<CatalogVideo>>();
		var running = RUNNING.putIfAbsent(key, mine);

		if(running != null) return running.get();

		try {
			var videos = resolve(context, anilistId, number);
			if(!videos.isEmpty()) CACHE.put(key, new Cached(System.currentTimeMillis(), videos));
			mine.complete(videos);
			return videos;
		} catch(Throwable t) {
			mine.completeExceptionally(t);
			throw t;
		} finally {
			RUNNING.remove(key, mine);
		}
	}

	/** Looks streams up ahead of time, so pressing play finds them ready. Failures are ignored. */
	private void prefetch(String anilistId, int number) {
		new Thread(() -> {
			try {
				lookup(anilistId + ":" + number, getAnyContext(), anilistId, number);
			} catch(Throwable ignored) {}
		}, "Anivexa-prefetch").start();
	}

	private List<CatalogVideo> resolve(Context context, String anilistId, int number) throws Exception {
		var info = AniMedia.load(context, anilistId);

		// Never guess: refuse episodes that can't exist for this season or haven't aired yet
		if(number < 1 || (info.episodes > 0 && number > info.episodes)) {
			throw new ZeroResultsException("This season has no episode " + number, R.string.nothing_found);
		}

		if(info.nextEpisode > 0 && number >= info.nextEpisode && info.nextAiringAt * 1000 > System.currentTimeMillis()) {
			throw new ZeroResultsException("Episode " + number + " has not aired yet", R.string.nothing_found);
		}

		var pool = Executors.newFixedThreadPool(32);

		try {
			var service = new ExecutorCompletionService<List<Candidate>>(pool);
			int tasks = 0;

			for(var audio : List.of("sub", "dub")) {
				for(var source : AnivexaManager.sources()) {
					if(!source.supports(audio)) continue;
					tasks++;

					service.submit(() -> {
						var found = new ArrayList<Candidate>();

						for(var stream : source.getStreams(context, info, audio, number)) {
							var candidate = new Candidate(source, audio, stream);
							// KiroApp's sources were already checked when they were built, don't ask twice
							if(source instanceof KiroSource) {
								candidate.hls = "hls".equals(stream.type());
								var matcher = HEIGHT.matcher(stream.title());
								if(matcher.find()) candidate.height = Integer.parseInt(matcher.group(1));
								candidate.latency = 800;
							} else inspect(context, candidate);

							if(candidate.height >= 0) found.add(candidate);
						}

						return found;
					});
				}
			}

			var all = new ArrayList<Candidate>();
			var end = System.currentTimeMillis() + DEADLINE_MS;
			boolean haveSub = false;
			int bestSubHeight = 0;

			for(int i = 0; i < tasks; i++) {
				var left = end - System.currentTimeMillis();
				if(left <= 0) break;

				// Once something subbed works, don't keep the user waiting for slow sites
				// Once a subbed stream works, wait only a moment for better ones. A full HD one is already good enough
				var grace = bestSubHeight >= 1080 ? 1_000L : GRACE_MS;
				var future = service.poll(haveSub ? Math.min(left, grace) : left, TimeUnit.MILLISECONDS);
				if(future == null) break;

				try {
					var found = future.get();
					all.addAll(found);
					for(var candidate : found) {
						if(!"sub".equals(candidate.audio)) continue;
						haveSub = true;
						bestSubHeight = Math.max(bestSubHeight, candidate.height);
					}
				} catch(Exception ignored) {}
			}

			// Subbed first, then the best resolution tier, then speed. The Rust core does this when it is installed
			rank(all);

			var subtitlesByAudio = collectSubtitles(context, all);
			var videos = new ArrayList<CatalogVideo>(all.size());

			for(var candidate : all) {
				var stream = candidate.stream;
				var headers = new StringBuilder();

				for(var header : stream.headers().entrySet()) {
					headers.append(header.getKey()).append(": ").append(header.getValue()).append('\n');
				}

				var base = candidate.source instanceof KiroSource
						? stream.title().replaceAll("\\s*\\d{3,4}p$", "")
						: candidate.source.getTitle();
				var title = base
						+ (candidate.height > 0 ? " • " + candidate.height + "p" : "")
						+ " • " + ("sub".equals(candidate.audio) ? (isHardsub(candidate) ? "Japanese • English Hardsub" : "Japanese • English Sub") : "English Dub");

				// Hard-subbed streams already have the English text burned into the picture, adding more would double it
				var video = new CatalogVideo(title, stream.url(), headers.toString(),
						isHardsub(candidate) ? new ArrayList<>() : new ArrayList<>(subtitlesByAudio.getOrDefault(candidate.audio, List.of())));

				video.setMimeType(candidate.hls ? "application/x-mpegURL" : null);
				videos.add(video);
			}

			return videos;
		} finally {
			pool.shutdownNow();
		}
	}

	private static void rank(List<Candidate> all) {
		var spec = new StringBuilder();

		for(var c : all) {
			if(spec.length() > 0) spec.append(';');
			spec.append("sub".equals(c.audio) ? 0 : 1).append(',').append(c.height).append(',').append(c.latency).append(',').append(c.hls ? 1 : 0);
		}

		var order = com.biaruuu.anikazu.nativecore.NativeCore.rankStreams(spec.toString(), all.size());

		if(order != null) {
			var sorted = new ArrayList<Candidate>(all.size());
			for(var index : order) sorted.add(all.get(index));
			all.clear();
			all.addAll(sorted);
			return;
		}

		all.sort(Comparator
				.comparingInt((Candidate c) -> "sub".equals(c.audio) ? 0 : 1)
				.thenComparingInt((Candidate c) -> -tier(c.height))
				.thenComparingDouble(c -> -score(c)));
	}

	/** Quality always wins, speed only breaks ties between servers of the same tier. */
	private static int tier(int height) {
		if(height >= 2160) return 5;
		if(height >= 1440) return 4;
		if(height >= 1080) return 3;
		if(height >= 720) return 2;
		if(height >= 480) return 1;
		return 0;
	}

	private static double score(@NonNull Candidate c) {
		var quality = Math.min(Math.max(c.height, 0), 2160) / 2160.0 * 60.0;
		var speed = 40.0 * (1.0 - Math.min(Math.max(c.latency, 0), 4000) / 4000.0);
		return quality + speed + (c.hls ? 3.0 : 0.0);
	}

	/**
	 * Fills in the real resolution (HLS master playlists list it) and the latency. Marks dead streams by height -1.
	 */
	private static void inspect(Context context, @NonNull Candidate candidate) {
		var stream = candidate.stream;
		candidate.hls = "hls".equals(stream.type()) || stream.url().contains(".m3u8");

		var matcher = HEIGHT.matcher(stream.title());
		if(matcher.find()) candidate.height = Integer.parseInt(matcher.group(1));

		try {
			if(candidate.hls) {
				var start = System.currentTimeMillis();
				var result = Net.request(context, stream.url(), stream.headers(), null);
				candidate.latency = System.currentTimeMillis() - start;

				if(result.code() < 200 || result.code() >= 300 || !result.body().contains("#EXTM3U")) {
					candidate.height = -1;
					return;
				}

				int best = 0;
				var resolution = RESOLUTION.matcher(result.body());
				while(resolution.find()) best = Math.max(best, Integer.parseInt(resolution.group(1)));
				if(best > 0) candidate.height = best;
			} else {
				var probe = Net.probe(context, stream.url(), stream.headers());
				candidate.latency = probe.millis();
				if(probe.code() >= 400) candidate.height = -1;
			}
		} catch(Exception ignored) {
			// Can't tell. Keep it, but it ranks low because of the default latency
		}
	}

	// ------------------------------------------------------------------ subtitles

	/**
	 * Merges the tracks of every stream of the same audio, downloads them to local files (so they don't depend
	 * on the site's headers or lifetime) and drops English captions from dubs.
	 */
	private Map<String, List<CatalogSubtitle>> collectSubtitles(Context context, @NonNull List<Candidate> candidates) {
		var result = new LinkedHashMap<String, List<CatalogSubtitle>>();
		var dir = new File(context.getCacheDir(), "subs");
		//noinspection ResultOfMethodCallIgnored
		dir.mkdirs();

		for(var audio : List.of("sub", "dub")) {
			var unique = new LinkedHashMap<String, StreamSource.Subtitle>();
			Map<String, String> headers = Map.of();

			for(var candidate : candidates) {
				if(!audio.equals(candidate.audio) || isHardsub(candidate)) continue;
				if(headers.isEmpty()) headers = candidate.stream.headers();

				for(var subtitle : candidate.stream.subtitles()) {
					if(subtitle.url() == null || subtitle.url().isBlank()) continue;
					if("dub".equals(audio) && !keepOnDub(subtitle.title())) continue;
					unique.putIfAbsent(subtitle.url(), subtitle);
				}
			}

			var list = new ArrayList<CatalogSubtitle>();
			int index = 0;

			for(var subtitle : unique.values()) {
				if(index++ >= 8) break;
				var local = download(context, dir, subtitle.url(), headers);
				// A dead link (or an HTML error page) isn't a subtitle
				if(local == null) continue;
				list.add(new CatalogSubtitle(subtitle.title(), local));
			}

			// English first, it is what most people want
			list.sort(Comparator.comparingInt(s -> isEnglish(s.getTitle()) ? 0 : 1));
			result.put(audio, list);
		}

		return result;
	}

	/** AnimePahe's subbed streams come with the English subtitles already burned into the video. */
	static boolean isHardsub(@NonNull Candidate candidate) {
		if(!"sub".equals(candidate.audio)) return false;

		var text = ((candidate.stream.title() == null ? "" : candidate.stream.title()) + " "
				+ (candidate.source.getTitle() == null ? "" : candidate.source.getTitle())).toLowerCase(java.util.Locale.ROOT);

		return text.contains("animepahe") || text.contains("hardsub") || text.contains("hard sub")
				|| text.contains("hsub") || text.contains("h-sub") || text.contains("burned") || text.contains("burnt");
	}

	static boolean isEnglish(@Nullable String title) {
		if(title == null) return false;
		var t = title.toLowerCase(java.util.Locale.ROOT);
		return t.contains("english") || t.equals("en") || t.startsWith("en ") || t.startsWith("en-") || t.contains("eng");
	}

	/** English captions on a dub only make sense for the hard of hearing (CC / SDH). */
	private static boolean keepOnDub(@Nullable String title) {
		if(!isEnglish(title)) return true;
		var t = title.toLowerCase(java.util.Locale.ROOT);
		return t.contains("cc") || t.contains("sdh") || t.contains("caption") || t.contains("dub");
	}

	/**
	 * @return A file: uri of the downloaded subtitle, or null when it can't be used
	 */
	@Nullable
	private static String download(Context context, File dir, String url, Map<String, String> headers) {
		try {
			var file = new File(dir, Integer.toHexString(url.hashCode()) + ".tmp");
			String text;

			try {
				var result = Net.request(context, url, headers, null);

				if(result.code() < 200 || result.code() >= 300) return null;
				text = result.body();
			} catch(Exception e) {
				// Offline or timed out, let the player try the original address itself
				return url;
			}

			var head = text.length() > 600 ? text.substring(0, 600) : text;
			var lower = head.toLowerCase(java.util.Locale.ROOT);

			if(text.isBlank() || text.length() > 3_000_000 || lower.contains("<html") || lower.contains("<!doctype")) return null;

			String extension;
			if(head.stripLeading().startsWith("WEBVTT") || head.contains("\uFEFFWEBVTT")) extension = ".vtt";
			else if(head.contains("[Script Info]") || head.contains("[V4")) extension = ".ass";
			else if(text.contains(" --> ") && text.contains(",")) extension = Pattern.compile("\\d\\d:\\d\\d:\\d\\d,\\d{3}").matcher(text).find() ? ".srt" : ".vtt";
			else return null;

			var target = new File(dir, Integer.toHexString(url.hashCode()) + extension);

			try(var out = new FileOutputStream(target)) {
				out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			}

			//noinspection ResultOfMethodCallIgnored
			file.delete();
			return target.toURI().toString();
		} catch(Exception e) {
			return null;
		}
	}
}
