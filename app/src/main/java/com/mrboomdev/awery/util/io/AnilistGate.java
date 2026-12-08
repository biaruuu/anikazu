package com.mrboomdev.awery.util.io;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

/**
 * Keeps the app inside AniList's rate limit (90 requests a minute) so it never gets blocked:
 * <ul>
 *   <li>identical queries are answered from a disk cache instead of asking again</li>
 *   <li>queries that are already in flight are shared, not repeated</li>
 *   <li>requests are paced with a small burst allowance</li>
 *   <li>when AniList still answers 429 the app waits for Retry-After, and shows the last known answer meanwhile</li>
 * </ul>
 */
public final class AnilistGate implements Interceptor {
	private static final String HOST = "graphql.anilist.co";
	private static final long FRESH_MS = 30 * 60_000L;
	private static final long STALE_MS = 7 * 24 * 3_600_000L;
	private static final int BURST = 12;
	private static final double REFILL_PER_SECOND = 1.25; // 75 a minute, under the 90 limit

	private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();
	private static final Object BUCKET = new Object();
	private static double tokens = BURST;
	private static long lastRefill = System.currentTimeMillis();
	private static volatile long blockedUntil;

	private final File dir;

	public AnilistGate(@NonNull File cacheDir) {
		this.dir = new File(cacheDir, "anilist");
		//noinspection ResultOfMethodCallIgnored
		dir.mkdirs();
	}

	@NonNull
	@Override
	public Response intercept(@NonNull Chain chain) throws IOException {
		var request = chain.request();

		if(!HOST.equals(request.url().host()) || request.body() == null) {
			return chain.proceed(request);
		}

		var buffer = new Buffer();
		request.body().writeTo(buffer);
		var body = buffer.readUtf8();
		var key = hash(body);
		var file = new File(dir, key);

		var fresh = read(file, FRESH_MS);
		if(fresh != null) return build(request, fresh);

		// One real request per query, the others wait for it and read the cache
		var lock = LOCKS.computeIfAbsent(key, k -> new Object());

		synchronized(lock) {
			try {
				fresh = read(file, FRESH_MS);
				if(fresh != null) return build(request, fresh);

				var stale = read(file, STALE_MS);

				if(System.currentTimeMillis() < blockedUntil) {
					if(stale != null) return build(request, stale);
					waitUntilUnblocked();
				}

				for(int attempt = 0; attempt < 3; attempt++) {
					takeToken();

					Response response;

					try {
						response = chain.proceed(request);
					} catch(IOException e) {
						if(stale != null) return build(request, stale);
						throw e;
					}

					if(response.code() == 429) {
						var retry = parseRetryAfter(response.header("Retry-After"));
						response.close();
						blockedUntil = System.currentTimeMillis() + retry;

						if(stale != null) return build(request, stale);
						if(retry > 10_000 || attempt == 2) {
							return build(request, "{\"errors\":[{\"message\":\"Rate limited\"}]}", 429);
						}

						sleep(retry + 250);
						continue;
					}

					var text = response.body() == null ? "" : response.body().string();

					// Only good answers are worth keeping
					if(response.isSuccessful() && text.contains("\"data\"") && !text.contains("\"errors\"")) {
						write(file, text);
					} else if(stale != null && !response.isSuccessful()) {
						return build(request, stale);
					}

					return response.newBuilder()
							.body(ResponseBody.create(text, response.body() == null ? null : response.body().contentType()))
							.build();
				}

				return build(request, "{\"errors\":[{\"message\":\"Rate limited\"}]}", 429);
			} finally {
				LOCKS.remove(key);
			}
		}
	}

	private static void takeToken() {
		while(true) {
			long wait;

			synchronized(BUCKET) {
				var now = System.currentTimeMillis();
				tokens = Math.min(BURST, tokens + (now - lastRefill) / 1000.0 * REFILL_PER_SECOND);
				lastRefill = now;

				if(tokens >= 1) {
					tokens -= 1;
					return;
				}

				wait = (long) ((1 - tokens) / REFILL_PER_SECOND * 1000) + 20;
			}

			sleep(wait);
		}
	}

	private static void waitUntilUnblocked() {
		var left = blockedUntil - System.currentTimeMillis();
		if(left > 0) sleep(Math.min(left, 10_000));
	}

	private static long parseRetryAfter(String header) {
		try {
			if(header != null) return Math.max(1, Long.parseLong(header.trim())) * 1000;
		} catch(NumberFormatException ignored) {}

		return 30_000;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch(InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static String read(File file, long maxAge) {
		try {
			if(!file.isFile() || System.currentTimeMillis() - file.lastModified() > maxAge) return null;
			return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		} catch(Exception e) {
			return null;
		}
	}

	private static void write(File file, String text) {
		try {
			Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
		} catch(Exception ignored) {}
	}

	private static Response build(okhttp3.Request request, String body) {
		return build(request, body, 200);
	}

	private static Response build(okhttp3.Request request, String body, int code) {
		return new Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(code)
				.message(code == 200 ? "OK" : "Too Many Requests")
				.body(ResponseBody.create(body, MediaType.get("application/json")))
				.build();
	}

	private static String hash(String text) {
		try {
			var digest = MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8));
			var out = new StringBuilder();
			for(var b : digest) out.append(String.format("%02x", b));
			return out.toString();
		} catch(Exception e) {
			return Integer.toHexString(text.hashCode());
		}
	}
}
