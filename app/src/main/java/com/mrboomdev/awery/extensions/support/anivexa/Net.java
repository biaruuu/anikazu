package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.mrboomdev.awery.util.io.HttpClient;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

/**
 * Blocking network helper for the built-in sources. Never call it from the UI thread.
 */
final class Net {
	static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
	private static OkHttpClient client;

	record Result(int code, String body, List<String> cookies) {}

	record Bytes(int code, byte[] data, String contentType) {}

	/** Like {@link #request} but keeps the body as it is. Needed for binary or scrambled answers. */
	static Bytes bytes(Context context, String url, @Nullable Map<String, String> headers) throws IOException {
		var builder = new Request.Builder().url(url).header("User-Agent", UA).get();

		if(headers != null) {
			for(var header : headers.entrySet()) builder.header(header.getKey(), header.getValue());
		}

		try(var response = client(context).newCall(builder.build()).execute()) {
			var type = response.header("Content-Type");
			return new Bytes(response.code(), response.body() != null ? response.body().bytes() : new byte[0], type == null ? "" : type);
		}
	}

	/** A client that gives up after {@code seconds}. */
	static OkHttpClient client(Context context, long seconds) {
		return client(context).newBuilder()
				.callTimeout(seconds, TimeUnit.SECONDS)
				.readTimeout(seconds, TimeUnit.SECONDS)
				.build();
	}

	private static synchronized OkHttpClient client(Context context) {
		if(client == null) {
			client = HttpClient.getClient(context).newBuilder()
					.connectTimeout(20, TimeUnit.SECONDS)
					.readTimeout(30, TimeUnit.SECONDS)
					.callTimeout(45, TimeUnit.SECONDS)
					.build();
		}

		return client;
	}

	/**
	 * @return The response body. Throws when the status code isn't 2xx.
	 */
	record Probe(int code, long millis) {}

	/**
	 * Cheap reachability check. Asks only for the first bytes and never reads the body.
	 */
	static Probe probe(Context context, String url, @Nullable Map<String, String> headers) throws IOException {
		var builder = new Request.Builder().url(url)
				.header("User-Agent", UA)
				.header("Range", "bytes=0-1");

		if(headers != null) {
			for(var header : headers.entrySet()) builder.header(header.getKey(), header.getValue());
		}

		var client = client(context).newBuilder().callTimeout(8, TimeUnit.SECONDS).build();
		var start = System.currentTimeMillis();

		try(var response = client.newCall(builder.build()).execute()) {
			return new Probe(response.code(), System.currentTimeMillis() - start);
		}
	}

	@NonNull
	static String get(Context context, String url, @Nullable Map<String, String> headers) throws IOException {
		var result = request(context, url, headers, null);

		if(result.code() < 200 || result.code() >= 300) {
			throw new IOException("HTTP " + result.code() + " for " + url);
		}

		return result.body();
	}

	@NonNull
	static String get(Context context, String url) throws IOException {
		return get(context, url, null);
	}

	@NonNull
	static Result request(Context context, String url, @Nullable Map<String, String> headers, @Nullable String jsonBody) throws IOException {
		var builder = new Request.Builder().url(url)
				.header("User-Agent", UA)
				.header("Accept-Language", "en-US,en;q=0.9");

		if(headers != null) {
			for(var header : headers.entrySet()) {
				builder.header(header.getKey(), header.getValue());
			}
		}

		if(jsonBody != null) {
			builder.post(RequestBody.create(jsonBody, MediaType.parse("application/json")));
		} else {
			builder.get();
		}

		try(var response = client(context).newCall(builder.build()).execute()) {
			var body = response.body() != null ? response.body().string() : "";
			return new Result(response.code(), body, response.headers("Set-Cookie"));
		}
	}
}
