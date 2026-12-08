package com.mrboomdev.awery.extensions.support.anivexa;

import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.CHROME;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.enc;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.gather;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.headers;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.json;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.source;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.subtitles;
import static com.mrboomdev.awery.extensions.support.anivexa.KiroKit.text;

import android.content.Context;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.mrboomdev.awery.extensions.support.anivexa.KiroKit.Out;
import com.mrboomdev.awery.extensions.support.anivexa.KiroKit.Provider;
import com.mrboomdev.awery.extensions.support.anivexa.KiroKit.Req;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Anikoto, talked to directly (no aggregator in between), with MegaPlay's player decoded here. It is a second route to
 * the same catalogue that doesn't depend on the Anivault server being awake.
 */
final class KiroDirect {
	private KiroDirect() {}

	// ====================================================================== Anikoto

	static final class Anikoto implements Provider {
		private static final String[] HOSTS = { "https://anikototv.bz", "https://anikototv.to", "https://anikoto.cz" };
		private static volatile String base;
		private static final Map<Integer, Show> SHOWS = new ConcurrentHashMap<>();

		private record Ep(int number, String ids, boolean sub, boolean dub, int mal) {}
		private record Show(String slug, List<Ep> episodes) {}

		@Override
		public String name() {
			return "Anikoto";
		}

		private static Map<String, String> page(String referer) {
			var map = new LinkedHashMap<String, String>();
			map.put("User-Agent", CHROME);
			map.put("Accept", "text/html,*/*");
			if(referer != null) map.put("Referer", referer);
			return map;
		}

		private static Map<String, String> ajaxHeaders(String referer) {
			var map = page(referer);
			map.put("X-Requested-With", "XMLHttpRequest");
			map.put("Accept", "application/json,*/*");
			return map;
		}

		@Nullable
		private static String host(Context context) {
			if(base != null) return base;

			for(var host : HOSTS) {
				try {
					var result = Net.request(context, host + "/", page(null), null);
					if(result.code() >= 200 && result.code() < 300) {
						base = host;
						return host;
					}
				} catch(Exception ignored) {}
			}

			return null;
		}

		private static List<Ep> episodes(String html) {
			var out = new ArrayList<Ep>();
			var tags = Pattern.compile("<a\\s+[^>]*data-id=\"[^\"]*\"[^>]*>").matcher(html);

			while(tags.find()) {
				var tag = tags.group();
				var number = attr(tag, "num");

				try {
					out.add(new Ep(Integer.parseInt(number), attr(tag, "ids"), "1".equals(attr(tag, "sub")), "1".equals(attr(tag, "dub")),
							attr(tag, "mal").matches("\\d+") ? Integer.parseInt(attr(tag, "mal")) : 0));
				} catch(NumberFormatException ignored) {}
			}

			return out;
		}

		private static String attr(String tag, String name) {
			var matcher = Pattern.compile("data-" + name + "=\"([^\"]*)\"").matcher(tag);
			return matcher.find() ? matcher.group(1) : "";
		}

		private static final Map<String, String> AUDIO = new ConcurrentHashMap<>();

		/** "Dub | Sub" or "Sub", read from Anikoto's episode list. Null when nothing is known. Blocking. */
		@Nullable
		static String audio(Context context, @Nullable List<String> titles) {
			if(titles == null || titles.isEmpty() || titles.get(0) == null) return null;

			var key = titles.get(0);
			var cached = AUDIO.get(key);
			if(cached != null) return cached.isEmpty() ? null : cached;

			var host = host(context);
			if(host == null) return null;

			String slug = null;
			double best = 0;
			var links = Pattern.compile("<a\\b([^>]*)>([\\s\\S]*?)</a>");

			for(var title : titles.stream().limit(2).toList()) {
				if(title == null) continue;
				var html = text(context, host + "/filter?keyword=" + enc(title), page(host + "/"));
				if(html == null) continue;

				var matcher = links.matcher(html);

				while(matcher.find()) {
					var href = Pattern.compile("href=[\"']([^\"']+)[\"']").matcher(matcher.group(1));
					if(!href.find()) continue;

					var slugMatch = Pattern.compile("/watch/([^\"/?#]+)").matcher(href.group(1));
					if(!slugMatch.find()) continue;

					var name = matcher.group(2).replaceAll("<[^>]*>", "").trim();
					if(name.isEmpty() || name.matches("\\d+")) continue;

					var score = KiroKit.titleScore(name, titles);

					if(score > best) {
						best = score;
						slug = slugMatch.group(1);
					}
				}

				if(best >= .9) break;
			}

			if(slug == null || best < .6) {
				AUDIO.put(key, "");
				return null;
			}

			var show = inspect(context, host, slug);
			if(show == null) return null;

			var result = show.episodes().stream().anyMatch(Ep::dub) ? "Dub | Sub" : "Sub";
			AUDIO.put(key, result);
			return result;
		}

		@Nullable
		private static Show inspect(Context context, String host, String slug) {
			var watch = text(context, host + "/watch/" + slug, page(host + "/"));
			if(watch == null) return null;

			var id = Pattern.compile("data-id=\"(\\d+)\"").matcher(watch);
			if(!id.find()) return null;

			var list = json(context, host + "/ajax/episode/list/" + id.group(1), ajaxHeaders(host + "/watch/" + slug));
			if(list == null) return null;

			var eps = episodes(list.optString("result", ""));
			return eps.isEmpty() ? null : new Show(slug, eps);
		}

		@Nullable
		private static Show find(Context context, Req request, String host) {
			var cached = SHOWS.get(request.animeId());
			if(cached != null) return cached;

			var found = new LinkedHashMap<String, String>();
			var links = Pattern.compile("<a\\b([^>]*)>([\\s\\S]*?)</a>");

			for(var title : request.titles().stream().limit(3).toList()) {
				var html = text(context, host + "/filter?keyword=" + enc(title), page(host + "/"));
				if(html == null) continue;

				var matcher = links.matcher(html);

				while(matcher.find()) {
					var href = Pattern.compile("href=[\"']([^\"']+)[\"']").matcher(matcher.group(1));
					if(!href.find()) continue;

					var slugMatch = Pattern.compile("/watch/([^\"/?#]+)").matcher(href.group(1));
					if(!slugMatch.find()) continue;

					var name = matcher.group(2).replaceAll("<[^>]*>", "").trim();
					if(name.matches("\\d+")) continue;
					found.putIfAbsent(slugMatch.group(1), name);
				}
			}

			// Best looking cards first, and only the ones whose season really is the wanted one
			var ordered = new ArrayList<Map.Entry<String, String>>();

			for(var entry : found.entrySet()) {
				var name = entry.getValue().isEmpty() ? entry.getKey().replace('-', ' ') : entry.getValue();
				if(!titleAndSeasonOk(name, entry.getKey(), request)) continue;
				ordered.add(Map.entry(entry.getKey(), name));
			}

			ordered.sort((a, b) -> Double.compare(KiroKit.titleScore(b.getValue(), request.titles()),
					KiroKit.titleScore(a.getValue(), request.titles())));

			var jobs = new ArrayList<Callable<Show>>();
			for(var entry : ordered.subList(0, Math.min(5, ordered.size()))) jobs.add(() -> inspect(context, host, entry.getKey()));

			var inspected = new ArrayList<Show>();

			try {
				for(var future : KiroKit.POOL.invokeAll(jobs, 20, TimeUnit.SECONDS)) {
					try {
						var show = future.get();
						if(show != null) inspected.add(show);
					} catch(Exception ignored) {}
				}
			} catch(InterruptedException e) {
				Thread.currentThread().interrupt();
			}

			Show pick = null;

			// Anikoto tells the MAL id of every episode, an exact check of the season
			if(request.malId() > 0) {
				for(var show : inspected) {
					if(show.episodes().stream().anyMatch(ep -> ep.mal() == request.malId())) {
						pick = show;
						break;
					}
				}
			}

			if(pick == null && !inspected.isEmpty()) pick = inspected.get(0);
			if(pick != null) SHOWS.put(request.animeId(), pick);
			return pick;
		}

		static boolean titleAndSeasonOk(String name, String slug, Req request) {
			var native_ = request.titles().stream()
					.mapToInt(t -> com.mrboomdev.awery.nativecore.NativeCore.seasonMatch(t, slug)).max().orElse(-1);

			if(native_ >= 0 && native_ < 65) return false;
			return KiroKit.titleScore(name, request.titles()) >= .6;
		}

		@Override
		public List<Out> resolve(Context context, Req request) {
			var host = host(context);
			if(host == null) return List.of();

			var show = find(context, request, host);

			if(show == null) {
				base = null; // the domain may have rotated, look again next time
				return List.of();
			}

			var jobs = new ArrayList<Callable<List<Out>>>();

			for(var audio : KiroKit.AUDIO) {
				for(var ep : show.episodes()) {
					if(ep.number() != request.episode() || !("dub".equals(audio) ? ep.dub() : ep.sub())) continue;
					jobs.add(() -> forAudio(context, host, ep, audio));
					break;
				}
			}

			return gather(jobs, 28);
		}

		private List<Out> forAudio(Context context, String host, Ep ep, String audio) {
			var list = json(context, host + "/ajax/server/list?servers=" + enc(ep.ids()), ajaxHeaders(host + "/"));
			if(list == null) return List.of();

			var html = list.optString("result", "");
			var jobs = new ArrayList<Callable<List<Out>>>();
			var seen = new LinkedHashSet<String>();

			var types = Pattern.compile("<div class=\"type\" data-type=\"([^\"]+)\">([\\s\\S]*?)</ul>\\s*</div>").matcher(html);

			while(types.find()) {
				var type = types.group(1);
				if(!(type.equals(audio) || ("sub".equals(audio) && type.equals("hsub")))) continue;

				var items = Pattern.compile("<li\\s+([^>]*data-link-id[^>]*)>([\\s\\S]*?)</li>").matcher(types.group(2));

				while(items.find()) {
					var link = Pattern.compile("data-link-id=\"([^\"]+)\"").matcher(items.group(1));
					if(!link.find()) continue;

					var name = items.group(2).replaceAll("<[^>]+>", "").trim();
					var lower = name.toLowerCase();
					if(type.equals("dl") || lower.contains("download") || lower.contains("kiwi")) continue;
					if(!seen.add(name + ":" + type) || seen.size() > 5) continue;

					var linkId = link.group(1);
					jobs.add(() -> server(context, host, linkId, name, audio));
				}
			}

			return gather(jobs, 24);
		}

		private List<Out> server(Context context, String host, String linkId, String name, String audio) {
			String embed = linkId;

			if(!linkId.startsWith("http")) {
				var result = json(context, host + "/ajax/server?get=" + enc(linkId), ajaxHeaders(host + "/"));
				var inner = result == null ? null : result.optJSONObject("result");
				embed = inner == null ? null : inner.optString("url", null);
			}

			if(embed == null || !embed.startsWith("http")) return List.of();

			var out = new ArrayList<Out>();

			// Some embeds carry the playlist itself, base64 after the hash
			if(embed.contains("#aHR0c")) {
				try {
					var direct = new String(Base64.decode(embed.substring(embed.indexOf('#') + 1), Base64.DEFAULT), StandardCharsets.UTF_8);

					if(direct.contains(".m3u8")) {
						var item = source(context, "Anikoto", name, direct, headers(KiroKit.origin(embed) + "/"), audio, List.of(), 0);
						if(item != null) out.add(item);
					}
				} catch(Exception ignored) {}
			}

			if(out.isEmpty()) {
				var details = MegaPlay.extract(context, embed);
				if(details == null) return out;

				var subs = subtitles(details.tracks());

				for(var url : details.sources()) {
					var item = source(context, "Anikoto", name, url, headers(details.origin() + "/"), audio, subs, 0);
					if(item != null) out.add(item);
				}
			}

			return out;
		}
	}

	// ====================================================================== MegaPlay player

	/** MegaPlay's embed hides the playlist behind AES; the key and IV are literals inside its own script. */
	static final class MegaPlay {
		record Details(String origin, List<String> sources, @Nullable JSONArray tracks) {}

		private static List<String> strings(String script) {
			var out = new LinkedHashSet<String>();
			var matcher = Pattern.compile("\"((?:\\\\.|[^\"\\\\\\n])*)\"|'((?:\\\\.|[^'\\\\\\n])*)'").matcher(script);

			while(matcher.find()) {
				var raw = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
				out.add(raw.replace("\\/", "/").replace("\\\"", "\"").replace("\\'", "'").replace("\\\\", "\\"));
			}

			return new ArrayList<>(out);
		}

		@Nullable
		private static String decrypt(@Nullable String value, String script) {
			if(value == null || value.isEmpty()) return null;

			byte[] data;

			try {
				data = Base64.decode(value, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
			} catch(Exception e) {
				return null;
			}

			if(data.length == 0 || data.length % 16 != 0) return null;

			var values = new ArrayList<String>();
			var ivs = new ArrayList<String>();

			for(var s : strings(script)) {
				var size = s.getBytes(StandardCharsets.UTF_8).length;
				if(size < 1 || size > 32) continue;
				values.add(s);
				if(size == 16) ivs.add(s);
			}

			for(var k : values) {
				var key = new byte[32];
				var raw = k.getBytes(StandardCharsets.UTF_8);
				System.arraycopy(raw, 0, key, 0, Math.min(raw.length, 32));

				for(var iv : ivs) {
					try {
						var cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
						cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv.getBytes(StandardCharsets.UTF_8)));
						var json = new JSONObject(new String(cipher.doFinal(data), StandardCharsets.UTF_8));

						var file = json.optString("file", json.optString("url", ""));

						if(file.isEmpty()) {
							var sources = json.optJSONObject("sources");
							if(sources != null) file = sources.optString("file", "");
						}

						if(file.isEmpty()) {
							var array = json.optJSONArray("sources");
							var first = array == null ? null : array.optJSONObject(0);
							if(first != null) file = first.optString("file", "");
						}

						if(!file.isEmpty()) return file;
					} catch(Exception ignored) {}
				}
			}

			return null;
		}

		@Nullable
		static Details extract(Context context, String embed) {
			try {
				var uri = URI.create(embed);
				var origin = uri.getScheme() + "://" + uri.getHost();

				var html = text(context, embed, Map.of("User-Agent", CHROME, "Accept", "text/html,*/*", "Referer", "https://hianimes.re/"));
				if(html == null) return null;

				var id = Pattern.compile("data-id=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
				if(!id.find()) return null;

				var fileId = id.group(1);
				var jobs = new ArrayList<Callable<String>>();
				var scripts = Pattern.compile("<script[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);

				while(scripts.find()) {
					var url = uri.resolve(scripts.group(1)).toString();
					jobs.add(() -> text(context, url, Map.of("User-Agent", CHROME, "Referer", embed)));
				}

				String script = null;

				for(var future : KiroKit.POOL.invokeAll(jobs, 15, TimeUnit.SECONDS)) {
					try {
						var body = future.get();

						if(body != null && Pattern.compile("getSources", Pattern.CASE_INSENSITIVE).matcher(body).find()
								&& Pattern.compile("AES-CBC", Pattern.CASE_INSENSITIVE).matcher(body).find()) {
							script = body;
							break;
						}
					} catch(Exception ignored) {}
				}

				if(script == null) return null;

				var routes = new ArrayList<String>();
				for(var s : strings(script)) if(s.matches("(?i)^stream/getSources[\\w/-]*$")) routes.add(s);
				routes.sort((a, b) -> Integer.compare(a.length(), b.length()));

				var legacy = routes.isEmpty() ? null : routes.get(0);
				String modern = null;

				for(var route : routes) {
					if(legacy != null && !route.equals(legacy) && route.startsWith(legacy)) {
						modern = route;
						break;
					}
				}

				var headers = Map.of("User-Agent", CHROME, "Accept", "application/json,*/*", "Referer", embed, "X-Requested-With", "XMLHttpRequest");

				JSONObject m = modern == null ? null : json(context, origin + "/" + modern + "?id=" + fileId + "&id=" + fileId, headers);
				JSONObject l = legacy == null ? null : json(context, origin + "/" + legacy + "?id=" + fileId + "&id=" + fileId, headers);

				var sources = new LinkedHashSet<String>();

				for(var data : new JSONObject[]{ m, l }) {
					if(data == null) continue;

					String url = null;
					var inner = data.optJSONObject("sources");
					if(inner != null && !inner.optString("file", "").isEmpty()) url = inner.optString("file");
					if(url == null) url = decrypt(data.optString("enc", ""), script);
					if(url != null) sources.add(url);
				}

				if(sources.isEmpty()) return null;
				var first = m != null ? m : l;
				return new Details(origin, new ArrayList<>(sources), first == null ? null : first.optJSONArray("tracks"));
			} catch(Exception e) {
				return null;
			}
		}
	}
}
