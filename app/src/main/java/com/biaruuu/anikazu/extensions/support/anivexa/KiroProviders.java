package com.biaruuu.anikazu.extensions.support.anivexa;

import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.AUDIO;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.CHROME;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.enc;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.gather;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.headers;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.heightOf;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.json;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.source;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.subtitles;
import static com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.text;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import com.biaruuu.anikazu.BuildConfig;
import com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.Out;
import com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.Provider;
import com.biaruuu.anikazu.extensions.support.anivexa.KiroKit.Req;

/**
 * Streaming providers ported from KiroApp. They find an episode by its AniList id when they can, and otherwise by a
 * title match that is scored against every title, the year and the episode count, so a wrong season isn't used.
 */
final class KiroProviders {
	private KiroProviders() {}

	/** Wakes the (free tier) Anivault server early. Best effort. */
	static void warmUp() {
		KiroKit.POOL.execute(() -> {
			try(var ignored = Net.client(com.biaruuu.anikazu.app.AweryLifecycle.getAnyContext(), 8).newCall(new okhttp3.Request.Builder().url(Anivault.BASE_URL + "/api/health").build()).execute()) {
				// The request itself is the wake-up call
			} catch(Throwable ignored) {}
		});
	}

	static List<StreamSource> all() {
		var list = new ArrayList<StreamSource>();

		for(Provider provider : new Provider[]{
				new Anivault(), new KiroDirect.Anikoto(), new Animetsu(), new Animex(), new Miruro(), new Gojo(), new AnimePahe(), new AniZone(), new FilipinoDub()
		}) list.add(new KiroSource(provider));

		return list;
	}

	// ====================================================================== Anivault (your own API)

	/** The Anivault API from KiroApp: MegaPlay, Anikoto and DesiDub, already proxied with clean headers. */
	static final class Anivault implements Provider {
		static final String BASE_URL = "https://kiroapp-api.onrender.com";
		private static final String[] SOURCES = { "megaplay", "anikoto", "desidub" };

		@Override
		public String name() {
			return "Anivault";
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var jobs = new ArrayList<Callable<List<Out>>>();

			for(var site : SOURCES) {
				jobs.add(() -> {
					// MegaPlay is keyed by the MAL id of this exact season. The others search by title, so check the season first
					if(!"megaplay".equals(site) && !seasonMatches(context, request, site)) return List.of();

					var audioJobs = new ArrayList<Callable<List<Out>>>();

					for(var audio : AUDIO) audioJobs.add(() -> {
						var out = fetch(context, request, site, audio);
						return out == null ? List.of() : List.of(out);
					});

					return gather(audioJobs, 28);
				});
			}

			return gather(jobs, 30);
		}

		@Nullable
		private Out fetch(Context context, Req request, String site, String audio) {
			var byMal = "megaplay".equals(site) && request.malId() > 0;
			var url = BASE_URL + "/api/watch?source=" + site + "&" + (byMal ? "malId=" + request.malId() : "anilistId=" + request.animeId())
					+ "&ep=" + request.episode() + "&type=" + audio;

			var json = json(context, url, Map.of("User-Agent", CHROME));
			if(json == null) return null;

			var mode = json.optString("playbackMode", "");
			String stream;

			if("hls".equals(mode)) stream = json.optString("hlsProxyUrl", "");
			else if("mp4".equals(mode)) stream = json.optString("mp4ProxyUrl", json.optString("streamUrl", ""));
			else return null; // iframe-only, nothing the player can use

			if(stream.isEmpty() || stream.equals("null")) return null;

			var server = json.optString("server", "");
			var label = pretty(site) + (server.isEmpty() || server.equalsIgnoreCase("MegaPlay Direct") ? "" : " " + server);

			// The API's subtitle proxy always converts to WebVTT
			return source(context, "Anivault", label, stream, Map.of("User-Agent", CHROME), audio, subtitles(json.optJSONArray("subtitles")), 0);
		}

		private boolean seasonMatches(Context context, Req request, String site) {
			var json = json(context, BASE_URL + "/api/episodes?anilistId=" + request.animeId() + "&source=" + site, Map.of("User-Agent", CHROME));
			if(json == null) return false;

			var siteId = json.optString("siteId", "");
			if(siteId.isEmpty() || json.optInt("count", 0) < request.episode()) return false;

			// Anikoto episode ids are "slug::num::ids::MAL id::time", an exact season check
			var episodes = json.optJSONArray("episodes");

			if(request.malId() > 0 && episodes != null) {
				for(int i = 0; i < episodes.length(); i++) {
					var episode = episodes.optJSONObject(i);
					if(episode == null) continue;

					var parts = episode.optString("id", "").split("::");

					if(parts.length > 3 && parts[3].matches("\\d+")) return Integer.parseInt(parts[3]) == request.malId();
				}
			}

			var name = siteId.replace('-', ' ').replaceAll("\\s+[0-9a-f]{4,}$", "");
			var wanted = request.titles();
			var native_ = wanted.stream().mapToInt(t -> com.biaruuu.anikazu.nativecore.NativeCore.seasonMatch(t, siteId)).max().orElse(-1);

			// The Rust core knows season markers ("2nd Season", "Part 2") exactly. Without it the title score decides alone
			if(native_ >= 0) return native_ >= 65;
			return KiroKit.titleScore(name, wanted) >= .6;
		}

		private static String pretty(String site) {
			return switch(site) {
				case "anikoto" -> "Anikoto";
				case "megaplay" -> "MegaPlay";
				case "desidub" -> "DesiDub";
				default -> site;
			};
		}
	}

	// ====================================================================== Animetsu

	/** Animetsu's four servers: Bee, Koto, Wave and GG. */
	static final class Animetsu implements Provider {
		@Override
		public String name() {
			return "Animetsu";
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var jobs = new ArrayList<Callable<List<Out>>>();

			for(var audio : AUDIO) {
				jobs.add(() -> bee(context, request, audio));
				jobs.add(() -> listed(context, request, audio, "Koto", "https://anshu.screenscape.me/watch/anikoto/" + request.animeId() + "/" + audio + "/anikoto-" + request.episode(), "hls", "https://megaplay.buzz/", true));
				jobs.add(() -> listed(context, request, audio, "Wave", "https://anshu.screenscape.me/watch/aniwaves/" + request.animeId() + "/" + audio + "/aniwaves-" + request.episode(), "hls", "https://play.echovideo.ru/", false));
				jobs.add(() -> listed(context, request, audio, "GG", "https://api.animetsu.site/watch/animegg/" + request.animeId() + "/" + audio + "/animegg-" + request.episode(), "mp4", "https://www.animegg.org/", false));
			}

			return gather(jobs, 26);
		}

		private List<Out> bee(Context context, Req request, String audio) {
			var referer = "https://beta.zanora.xyz/";
			var api = json(context, "https://api.aniclover.cc/api/watch/" + request.animeId() + "/" + audio + "/" + request.episode(), headers(referer));
			if(api == null || !api.optBoolean("success")) return List.of();

			var url = api.optString("streamUrl", "");

			if(url.isEmpty()) {
				var streams = api.optJSONArray("streams");
				var first = streams != null ? streams.optJSONObject(0) : null;
				if(first != null) url = first.optString("url", "");
			}

			if(!url.startsWith("http")) return List.of();

			var subs = subtitles(api.optJSONArray("subtitles") != null ? api.optJSONArray("subtitles") : api.optJSONArray("tracks"));
			var out = source(context, name(), "Bee", url, headers(referer), audio, subs, 0);
			return out == null ? List.of() : List.of(out);
		}

		private List<Out> listed(Context context, Req request, String audio, String label, String apiUrl, String type, String defaultReferer, boolean withSubs) {
			var api = json(context, apiUrl, headers("https://animetsu.site/"));
			if(api == null) return List.of();

			var streams = api.optJSONArray("streams");
			var jobs = new ArrayList<Callable<List<Out>>>();
			List<StreamSource.Subtitle> shared = List.of();

			if(withSubs) {
				var first = streams != null ? streams.optJSONObject(0) : null;
				shared = subtitles(first != null && first.optJSONArray("subtitles") != null ? first.optJSONArray("subtitles") : api.optJSONArray("subtitles"));
			}

			final var subs = shared;
			int count = 0;

			for(int i = 0; streams != null && i < streams.length(); i++) {
				var stream = streams.optJSONObject(i);
				if(stream == null) continue;

				var url = stream.optString("url", "");
				if(!stream.optString("type").equals(type) || !url.startsWith("http") || count >= 3) continue;
				count++;

				var referer = label.equals("GG") ? defaultReferer : stream.optString("referer", defaultReferer);
				if(referer.isEmpty()) referer = defaultReferer;

				var server = stream.optString("server", "");
				var name = server.isEmpty() || server.equals(label) ? label : label + " " + server;
				var quality = heightOf(stream.optString("quality", ""));
				final var finalReferer = referer;

				jobs.add(() -> {
					var out = source(context, name(), name, url, headers(finalReferer), audio, subs, quality);
					return out == null ? List.of() : List.of(out);
				});
			}

			if(jobs.isEmpty() && type.equals("hls")) {
				var url = api.optString("proxied_stream_url", "");
				if(url.isEmpty()) url = api.optString("stream_url", "");

				if(url.startsWith("http")) {
					final var finalUrl = url;

					jobs.add(() -> {
						var out = source(context, name(), label + " HD-1", finalUrl, headers(defaultReferer), audio, subs, 0);
						return out == null ? List.of() : List.of(out);
					});
				}
			}

			return gather(jobs, 22);
		}
	}

	// ====================================================================== Animex

	/** Animex.one, found through the page address of the AniList id. */
	static final class Animex implements Provider {
		private static final String API = "https://pp.animex.one/rest/api";
		private static final Map<String, String> HEADERS = Map.of(
				"User-Agent", CHROME, "Origin", "https://animex.one", "Referer", "https://animex.one/", "Accept", "*/*");
		private final Map<Integer, String> slugs = new ConcurrentHashMap<>();

		@Override
		public String name() {
			return "Animex";
		}

		@Nullable
		private String slug(Context context, int id) {
			var known = slugs.get(id);
			if(known != null) return known;

			var html = text(context, "https://animex.one/anime/" + id, HEADERS);
			if(html == null) return null;

			var matcher = Pattern.compile("slug:\"([^\"]+)\"").matcher(html);
			if(!matcher.find()) return null;

			slugs.put(id, matcher.group(1));
			return matcher.group(1);
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var slug = slug(context, request.animeId());
			if(slug == null) return List.of();

			var servers = json(context, API + "/servers?id=" + slug + "&epNum=" + request.episode(), HEADERS);
			if(servers == null) return List.of();

			var jobs = new ArrayList<Callable<List<Out>>>();

			for(var audio : AUDIO) {
				var list = servers.optJSONArray(audio.equals("dub") ? "dubProviders" : "subProviders");
				if(list == null) continue;

				for(int i = 0; i < Math.min(list.length(), 3); i++) {
					var provider = list.optJSONObject(i);
					if(provider == null) continue;

					var id = provider.optString("id", "");
					if(id.isEmpty()) continue;

					var name = provider.optString("serverName", id);

					jobs.add(() -> {
						var out = sourceFor(context, request, slug, audio, id, name);
						return out == null ? List.of() : List.of(out);
					});
				}
			}

			return gather(jobs, 26);
		}

		@Nullable
		private Out sourceFor(Context context, Req request, String slug, String audio, String providerId, String name) {
			var data = json(context, API + "/sources?id=" + slug + "&epNum=" + request.episode() + "&type=" + audio + "&providerId=" + providerId, HEADERS);
			var sources = data != null ? data.optJSONArray("sources") : null;
			if(sources == null) return null;

			JSONObject pick = null;

			for(int i = 0; i < sources.length(); i++) {
				var item = sources.optJSONObject(i);
				if(item == null || !item.optString("url", "").startsWith("http")) continue;

				var hls = item.optString("url").contains(".m3u8") || item.optString("type").equals("video/mpegurl");
				if(pick == null || hls) pick = item;
				if(hls) break;
			}

			if(pick == null) return null;

			var merged = new LinkedHashMap<>(HEADERS);
			var extra = data.optJSONObject("headers");

			if(extra != null) {
				for(var keys = extra.keys(); keys.hasNext(); ) {
					var key = keys.next();
					merged.put(key, extra.optString(key));
				}
			}

			return source(context, name(), name, pick.optString("url"), merged, audio, subtitles(data.optJSONArray("tracks")), heightOf(pick.optString("quality", "")));
		}
	}

	// ====================================================================== Miruro

	/** Miruro: the catalogue answers with a scrambled, compressed body that is decoded here. */
	static final class Miruro implements Provider {
		private static final String BASE = "https://www.miruro.bz";
		private static final byte[] XOR_KEY = "miruro/catalog".getBytes(StandardCharsets.UTF_8);
		private final Map<Integer, String> ids = new ConcurrentHashMap<>();

		private static Map<String, String> apiHeaders() {
			var map = new LinkedHashMap<String, String>();
			map.put("Accept", "application/octet-stream, application/json, */*");
			map.put("Accept-Language", "en-US,en;q=0.9");
			map.put("Referer", BASE + "/");
			map.put("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/155.0.0.0 Mobile Safari/537.36");
			map.put("sec-fetch-site", "same-origin");
			map.put("sec-fetch-mode", "cors");
			map.put("sec-fetch-dest", "empty");
			return map;
		}

		@Override
		public String name() {
			return "Miruro";
		}

		@Nullable
		private JSONObject fetch(Context context, String url) {
			try {
				var response = Net.bytes(context, url, apiHeaders());
				if(response.code() < 200 || response.code() >= 300) return null;

				String body;

				if(response.contentType().contains("octet-stream")) {
					var data = response.data();
					var plain = new byte[data.length];
					for(int i = 0; i < data.length; i++) plain[i] = (byte) (data[i] ^ XOR_KEY[i % XOR_KEY.length]);

					try(var gzip = new GZIPInputStream(new ByteArrayInputStream(plain))) {
						var out = new java.io.ByteArrayOutputStream();
						var buffer = new byte[8192];
						int read;
						while((read = gzip.read(buffer)) > 0) out.write(buffer, 0, read);
						body = out.toString("UTF-8");
					}
				} else body = new String(response.data(), StandardCharsets.UTF_8);

				return new JSONObject(body);
			} catch(Exception e) {
				return null;
			}
		}

		@Nullable
		private String idFor(Context context, Req request) {
			var known = ids.get(request.animeId());
			if(known != null) return known;

			for(var title : request.titles()) {
				var data = fetch(context, BASE + "/api/v1/anime?q=" + enc(title) + "&limit=15&sort=-popularity");
				var array = data != null ? data.optJSONArray("data") : null;
				if(array == null) continue;

				for(int i = 0; i < array.length(); i++) {
					var item = array.optJSONObject(i);
					var external = item != null ? item.optJSONObject("external_ids") : null;
					var anilist = external != null ? external.optJSONArray("anilist") : null;
					if(anilist == null) continue;

					for(int j = 0; j < anilist.length(); j++) {
						if(String.valueOf(anilist.opt(j)).equals(String.valueOf(request.animeId()))) {
							var id = item.optString("id", "");

							if(!id.isEmpty()) {
								ids.put(request.animeId(), id);
								return id;
							}
						}
					}
				}
			}

			return null;
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var id = idFor(context, request);
			if(id == null) return List.of();

			var play = fetch(context, BASE + "/api/v1/anime/" + id + "/episodes/" + request.episode() + "/play");
			var tracks = play != null ? play.optJSONArray("tracks") : null;
			if(tracks == null) return List.of();

			var jobs = new ArrayList<Callable<List<Out>>>();

			for(int i = 0; i < tracks.length(); i++) {
				var track = tracks.optJSONObject(i);
				if(track == null) continue;

				var audio = track.optString("track").equalsIgnoreCase("dub") ? "dub" : "sub";
				var providers = track.optJSONArray("providers");
				if(providers == null) continue;

				int count = 0;

				for(int p = 0; p < providers.length(); p++) {
					var provider = providers.optJSONObject(p);
					var servers = provider != null ? provider.optJSONArray("servers") : null;
					if(servers == null) continue;

					for(int s = 0; s < servers.length(); s++) {
						var server = servers.optJSONObject(s);
						if(server == null) continue;

						var extra = server.optJSONObject("headers");
						var referer = extra != null ? extra.optString("Referer", "") : "";
						if(referer.isEmpty()) referer = BASE + "/";
						if(referer.contains("ibyteimg.com") || referer.contains("vivibebe.site")) continue;

						JSONObject stream = null;
						var streams = server.optJSONArray("streams");

						for(int k = 0; streams != null && k < streams.length(); k++) {
							var candidate = streams.optJSONObject(k);
							if(candidate != null && candidate.optString("url").startsWith("http")) {
								stream = candidate;
								break;
							}
						}

						if(stream == null || count >= 4) continue;
						count++;

						var subsArray = server.optJSONArray("subtitles");
						if(subsArray == null) subsArray = provider.optJSONArray("subtitles");
						if(subsArray == null) subsArray = track.optJSONArray("subtitles");

						var label = (provider.optString("provider", "") + " " + server.optString("server", "")).trim();
						if(label.isEmpty()) label = "Server";

						var headers = headers(referer);
						if(extra != null && !extra.optString("Origin", "").isEmpty()) headers.put("Origin", extra.optString("Origin"));

						final var url = stream.optString("url");
						final var quality = heightOf(stream.optString("resolution", stream.optString("quality", "")));
						final var finalLabel = label;
						final var subs = subtitles(subsArray);

						jobs.add(() -> {
							var out = source(context, name(), finalLabel, url, headers, audio, subs, quality);
							return out == null ? List.of() : List.of(out);
						});
					}
				}
			}

			return gather(jobs, 26);
		}
	}

	// ====================================================================== Gojo

	/** Gojo (animetsu.live), found by AniList id. */
	static final class Gojo implements Provider {
		private static final String API = "https://animetsu.live/v2/api/anime";
		private static final String PROXY = "https://swiftstream.top/proxy";
		private static final String REFERER = "https://animetsu.live/";

		@Override
		public String name() {
			return "Gojo";
		}

		private static String absolute(String url) {
			return url.startsWith("/") ? PROXY + url : url;
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var h = headers(REFERER);
			var body = text(context, API + "/servers/" + request.animeId() + "/" + request.episode(), h);
			if(body == null) return List.of();

			JSONArray servers;

			try {
				var trimmed = body.trim();

				if(trimmed.startsWith("[")) servers = new JSONArray(trimmed);
				else {
					var object = new JSONObject(trimmed);
					servers = object.optJSONArray("servers") != null ? object.optJSONArray("servers")
							: object.optJSONArray("data") != null ? object.optJSONArray("data") : new JSONArray();
				}
			} catch(Exception e) {
				return List.of();
			}

			var jobs = new ArrayList<Callable<List<Out>>>();

			for(int i = 0; i < Math.min(servers.length(), 4); i++) {
				var entry = servers.optJSONObject(i);
				var id = entry != null ? entry.optString("id", "") : servers.optString(i, "");
				if(id.isEmpty()) continue;

				var label = Character.toUpperCase(id.charAt(0)) + id.substring(1);

				for(var audio : AUDIO) {
					jobs.add(() -> {
						var data = json(context, API + "/oppai/" + request.animeId() + "/" + request.episode() + "?server=" + enc(id) + "&source_type=" + audio, h);
						var sources = data != null ? data.optJSONArray("sources") : null;
						if(sources == null) return List.of();

						var subs = subtitles(fixSubs(data.optJSONArray("subs")));
						var out = new ArrayList<Out>();

						for(int k = 0; k < Math.min(sources.length(), 2); k++) {
							var item = sources.optJSONObject(k);
							if(item == null) continue;

							var url = absolute(item.optString("url", ""));
							if(!url.startsWith("http")) continue;

							var result = source(context, name(), label, url, h, audio, subs, heightOf(item.optString("quality")));
							if(result != null) out.add(result);
						}

						return out;
					});
				}
			}

			return gather(jobs, 25);
		}

		@Nullable
		private static JSONArray fixSubs(@Nullable JSONArray array) {
			if(array == null) return null;
			var out = new JSONArray();

			for(int i = 0; i < array.length(); i++) {
				var item = array.optJSONObject(i);
				if(item == null) continue;

				try {
					out.put(new JSONObject().put("url", absolute(item.optString("url", ""))).put("label", item.optString("lang", "English")));
				} catch(Exception ignored) {}
			}

			return out;
		}
	}

	// ====================================================================== AnimePahe

	/** AnimePahe, with the Kwik embed unpacked here. */
	static final class AnimePahe implements Provider {
		private static final String[] DOMAINS = { "animepahe.pw", "animepahe.ru", "animepahe.si", "animepahe.com" };
		private volatile String domain;
		private final Map<Integer, String> sessions = new ConcurrentHashMap<>();

		@Override
		public String name() {
			return "AnimePahe";
		}

		@Nullable
		private JSONObject api(Context context, String path) {
			var order = new ArrayList<String>();
			if(domain != null) order.add(domain);
			for(var d : DOMAINS) if(!d.equals(domain)) order.add(d);

			for(var d : order) {
				var h = new LinkedHashMap<String, String>();
				h.put("User-Agent", CHROME);
				h.put("Cookie", "__ddg1=;__ddg2_=");
				h.put("Referer", "https://" + d + "/");
				h.put("Accept", "application/json");

				var json = json(context, "https://" + d + "/api?" + path, h);

				if(json != null) {
					domain = d;
					return json;
				}
			}

			return null;
		}

		private String site() {
			return "https://" + (domain != null ? domain : DOMAINS[0]) + "/";
		}

		@Nullable
		private String findSession(Context context, Req request) {
			var known = sessions.get(request.animeId());
			if(known != null) return known;

			JSONObject best = null;
			double bestScore = 0;

			for(var query : KiroKit.queries(request)) {
				var response = api(context, "m=search&q=" + enc(query));
				var list = response != null ? response.optJSONArray("data") : null;
				if(list == null) continue;

				for(int i = 0; i < list.length(); i++) {
					var item = list.optJSONObject(i);
					if(item == null) continue;

					double score = KiroKit.titleScore(item.optString("title"), request.titles());
					int year = item.optInt("year", 0);
					if(request.year() > 0 && year > 0) score += year == request.year() ? .1 : -.15;
					int episodes = item.optInt("episodes", 0);
					if(request.total() > 0 && episodes > 0 && episodes == request.total()) score += .05;

					if(score > bestScore) {
						bestScore = score;
						best = item;
					}
				}

				if(bestScore >= .95) break;
			}

			if(best == null || bestScore < .6) return null;

			var session = best.optString("session", "");
			if(session.isEmpty()) return null;

			sessions.put(request.animeId(), session);
			return session;
		}

		/** The release entry for exactly this episode number. */
		@Nullable
		private JSONObject episodeSession(Context context, String anime, int episode) {
			int first = (episode - 1) / 30 + 1;

			for(var page : new int[]{ first, first - 1, first + 1 }) {
				if(page < 1) continue;

				var response = api(context, "m=release&id=" + anime + "&sort=episode_asc&page=" + page);
				var data = response != null ? response.optJSONArray("data") : null;
				if(data == null) continue;

				for(int i = 0; i < data.length(); i++) {
					var item = data.optJSONObject(i);
					if(item == null) continue;

					var number = item.optDouble("episode", -1);
					if((int) number == episode && number % 1 == 0) return item;
				}
			}

			return null;
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var anime = findSession(context, request);
			if(anime == null) return List.of();

			var entry = episodeSession(context, anime, request.episode());
			if(entry == null) return List.of();

			var site = site();
			var h = new LinkedHashMap<String, String>();
			h.put("User-Agent", CHROME);
			h.put("Cookie", "__ddg1=;__ddg2_=");
			h.put("Referer", site);

			var html = text(context, site + "play/" + anime + "/" + entry.optString("session"), h);
			if(html == null) return List.of();

			var jobs = new ArrayList<Callable<List<Out>>>();
			var seen = new java.util.HashSet<String>();
			var matcher = Pattern.compile("<button[^>]*data-src=\"([^\"]+)\"[^>]*>", Pattern.DOTALL).matcher(html);

			while(matcher.find() && jobs.size() < 6) {
				var tag = matcher.group();
				var embed = matcher.group(1);
				if(!seen.add(embed)) continue;

				var resolution = group(tag, "data-resolution=\"(\\d+)\"");
				int height = resolution.isEmpty() ? 0 : Integer.parseInt(resolution);
				var dub = group(tag, "data-audio=\"([^\"]*)\"").toLowerCase().startsWith("eng");
				var fansub = group(tag, "data-fansub=\"([^\"]*)\"");

				jobs.add(() -> {
					var m3u8 = kwik(context, embed, site);
					if(m3u8 == null) return List.of();

					var label = (fansub + " " + (height > 0 ? height + "p" : "")).trim();
					var out = source(context, name(), label.isEmpty() ? "Kwik" : label, m3u8, headers("https://kwik.cx/"), dub ? "dub" : "sub", List.of(), height);
					return out == null ? List.of() : List.of(out);
				});
			}

			return gather(jobs, 25);
		}

		private static String group(String text, String regex) {
			var matcher = Pattern.compile(regex).matcher(text);
			return matcher.find() ? matcher.group(1) : "";
		}

		/** Unpacks the Kwik embed page (a packed JavaScript snippet) to find its HLS playlist. */
		@Nullable
		private static String kwik(Context context, String embed, String referer) {
			var html = text(context, embed, Map.of("User-Agent", CHROME, "Referer", referer));
			if(html == null) return null;

			var pack = Pattern.compile("\\}\\s*\\('(.*)',\\s*(\\d+),\\s*(\\d+),\\s*'(.*?)'\\.split\\('\\|'\\)", Pattern.DOTALL).matcher(html);
			var text = html;

			if(pack.find()) {
				var payload = pack.group(1).replace("\\\\", "\\").replace("\\'", "'");
				int radix = Integer.parseInt(pack.group(2));
				var words = pack.group(4).split("\\|", -1);
				var alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
				var result = new StringBuilder();
				var token = Pattern.compile("\\b\\w+\\b").matcher(payload);
				int last = 0;

				while(token.find()) {
					result.append(payload, last, token.start());
					last = token.end();

					long value = 0;
					boolean valid = true;

					for(char c : token.group().toCharArray()) {
						int digit = alphabet.indexOf(c);

						if(digit < 0 || digit >= radix) {
							valid = false;
							break;
						}

						value = value * radix + digit;
					}

					if(valid && value < words.length && !words[(int) value].isEmpty()) result.append(words[(int) value]);
					else result.append(token.group());
				}

				result.append(payload.substring(last));
				text = result.toString();
			}

			var found = Pattern.compile("source\\s*=\\s*['\"]([^'\"]+\\.m3u8[^'\"]*)['\"]").matcher(text);
			return found.find() ? found.group(1) : null;
		}
	}

	// ====================================================================== AniZone

	static final class AniZone implements Provider {
		private static final String BASE = "https://anizone.to";
		private static final Map<String, String> HEADERS = Map.of("User-Agent", CHROME, "Referer", BASE + "/");
		private final Map<Integer, String> pages = new ConcurrentHashMap<>();

		@Override
		public String name() {
			return "AniZone";
		}

		/** The JSON a page hands to its Alpine x-data attribute. */
		@Nullable
		private static Object xdata(String page, @Nullable String key) {
			var pattern = key == null ? "JSON\\.parse\\('(.+?)'\\)" : key + ":\\s*JSON\\.parse\\('(.+?)'\\)";
			var matcher = Pattern.compile(pattern, Pattern.DOTALL).matcher(page.replace("&quot;", "\"").replace("&#039;", "'").replace("&amp;", "&"));
			if(!matcher.find()) return null;

			var raw = matcher.group(1).replace("\\u0022", "\"");

			try {
				return raw.trim().startsWith("[") ? new JSONArray(raw) : new JSONObject(raw);
			} catch(Exception e) {
				return null;
			}
		}

		@Nullable
		private String alias(Context context, Req request) {
			var known = pages.get(request.animeId());
			if(known != null) return known;

			String best = null;
			double bestScore = 0;

			for(var query : KiroKit.queries(request)) {
				var page = text(context, BASE + "/anime?search=" + enc(query), HEADERS);
				if(page == null || !(xdata(page, null) instanceof JSONArray array)) continue;

				for(int i = 0; i < array.length(); i++) {
					var item = array.optJSONObject(i);
					if(item == null) continue;

					var score = KiroKit.titleScore(item.optString("main_title"), request.titles());

					if(score > bestScore) {
						bestScore = score;
						best = item.optString("url", "").replace("\\", "");
					}
				}

				if(bestScore >= .95) break;
			}

			if(best == null || best.isEmpty() || bestScore < .6) return null;

			pages.put(request.animeId(), best);
			return best;
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var url = alias(context, request);
			if(url == null) return List.of();

			var page = text(context, url, HEADERS);
			if(page == null) return List.of();

			var found = xdata(page, "items") != null ? xdata(page, "items") : xdata(page, null);
			if(!(found instanceof JSONArray items)) return List.of();

			// Episodes are numbered from 1 in order. Refuse a list that can't hold this one
			if(request.episode() < 1 || request.episode() > items.length()) return List.of();

			var entry = items.optJSONObject(request.episode() - 1);
			var episodeUrl = entry != null ? entry.optString("url", "").replace("\\", "") : "";
			if(!episodeUrl.startsWith("http")) return List.of();

			var watch = text(context, episodeUrl, HEADERS);
			if(watch == null || !(xdata(watch, null) instanceof JSONObject data)) return List.of();

			var src = data.optString("src", "").replace("\\", "");
			if(!src.startsWith("http")) return List.of();

			var out = source(context, name(), "Default", src, headers(BASE + "/"), "sub", subtitles(data.optJSONArray("subtitles")), 0);
			return out == null ? List.of() : List.of(out);
		}
	}

	// ====================================================================== Filipino dub

	/**
	 * Your Filipino dub library (Firestore collection "tagdub"). It needs the Firebase project id and web API key
	 * as the build secrets FIREBASE_PROJECT_ID and FIREBASE_API_KEY. Without them it quietly offers nothing.
	 */
	static final class FilipinoDub implements Provider {
		@Override
		public String name() {
			return "Filipino Dub";
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var project = BuildConfig.FIREBASE_PROJECT_ID;
			var key = BuildConfig.FIREBASE_API_KEY;
			if(project.isBlank() || key.isBlank()) return List.of();

			var json = json(context, "https://firestore.googleapis.com/v1/projects/" + project + "/databases/(default)/documents/tagdub/"
					+ request.animeId() + "_" + request.episode() + "?key=" + key, Map.of("Accept", "application/json"));
			var fields = json != null ? json.optJSONObject("fields") : null;
			if(fields == null) return List.of();

			var urlField = fields.optJSONObject("url");
			var url = urlField != null ? urlField.optString("stringValue", "") : "";
			if(!url.startsWith("http")) return List.of();

			var refererField = fields.optJSONObject("referer");
			var referer = refererField != null ? refererField.optString("stringValue", "") : "";
			var qualityField = fields.optJSONObject("quality");
			var quality = qualityField != null ? qualityField.optInt("integerValue", 0) : 0;

			var h = referer.startsWith("http") ? headers(referer) : new HashMap<>(Map.of("User-Agent", CHROME));

			// It is the only copy of this audio, so it is offered even when the quick check fails and the player reports it
			var checked = KiroKit.check(context, url, h);
			var hls = checked != null ? checked.hls() : url.split("\\?")[0].endsWith(".m3u8");
			var height = checked != null && checked.height() > 0 ? checked.height() : quality;

			return List.of(new Out("dub", new StreamSource.Stream("Filipino Dub" + (height > 0 ? " " + height + "p" : ""), url, hls ? "hls" : "mp4", h, List.of())));
		}
	}
}
