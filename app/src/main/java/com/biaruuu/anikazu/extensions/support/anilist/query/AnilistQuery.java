package com.biaruuu.anikazu.extensions.support.anilist.query;

import static com.biaruuu.anikazu.app.AweryLifecycle.getAnyContext;

import android.content.Context;

import com.biaruuu.anikazu.R;
import com.biaruuu.anikazu.extensions.support.anilist.data.AnilistPage;
import com.biaruuu.anikazu.sdk.util.MimeTypes;
import com.biaruuu.anikazu.sdk.util.exceptions.InvalidSyntaxException;
import com.biaruuu.anikazu.util.exceptions.ZeroResultsException;
import com.biaruuu.anikazu.util.graphql.GraphQLAdapter;
import com.biaruuu.anikazu.util.graphql.GraphQLParser;
import com.biaruuu.anikazu.util.io.HttpClient;
import com.squareup.moshi.JsonDataException;
import com.squareup.moshi.Moshi;
import com.squareup.moshi.Types;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public abstract class AnilistQuery<T> {
	private ResponseCallback<Throwable> exceptionCallback;
	private Runnable finallyCallback;
	private Throwable e;
	private boolean didFinished;

	protected abstract T processJson(String json) throws IOException;

	public abstract String getQuery();

	public String getVariables() {
		return "";
	}

	public boolean useToken() {
		return true;
	}

	public int getCacheTime() {
		return 60_000;
	}

	private void executeQueryHttp(Context context, ResponseCallback<String> callback) {
		executeQueryHttp(context, callback, 0);
	}

	private void executeQueryHttp(Context context, ResponseCallback<String> callback, int attempt) {
		var data = new HashMap<String, String>() {{
			put("query", getQuery());
			put("variables", getVariables());
		}};

		if(useToken()/* && Anilist.INSTANCE.getToken() != null*/) {
			//headers.put("Authorization", "Bearer " + Anilist.INSTANCE.getToken());
		}

		var moshi = new Moshi.Builder().build();
		var adapter = moshi.adapter(Types.newParameterizedType(Map.class, String.class, String.class));
		var json = adapter.toJson(data);

		HttpClient.post("https://graphql.anilist.co")
				.setBody(json, MimeTypes.JSON)
				.setCache(getCacheTime(), attempt == 0 ? HttpClient.CacheMode.CACHE_FIRST : HttpClient.CacheMode.NETWORK_ONLY)
				.addHeader("Content-Type", "application/json")
				.addHeader("Accept", "application/json")
				.callAsync(context, new HttpClient.HttpCallback() {
					@Override
					public void onResponse(HttpClient.HttpResponse response) {
						var text = response.getText();

						// AniList says "Too Many Requests", or answers with a page instead of data: wait and ask again
						if(attempt < 4 && (text == null || !text.startsWith("{") || text.contains("Too Many Requests"))) {
							new Thread(() -> {
								try { Thread.sleep(1200L * (attempt + 1)); } catch(InterruptedException ignored) {}
								executeQueryHttp(context, callback, attempt + 1);
							}, "anilist-retry").start();

							return;
						}

						if(text == null || !text.startsWith("{")) {
							throw new InvalidSyntaxException(getAnyContext().getString(R.string.server_down));
						}

						callback.onResponse(text);
					}

					@Override
					public void onError(Throwable e) {
						resolveException(e);
					}
				});
	}

	public AnilistQuery<T> executeQuery(Context context, ResponseCallback<T> callback) {
		executeQueryHttp(context, response -> {
			T processed;

			try {
				processed = processJson(response);
			} catch(Exception e) {
				resolveException(new JsonDataException("Failed to process a json! " + response, e));
				return;
			}

			if(processed instanceof Collection<?> collection) {
				if(collection.isEmpty()) {
					resolveException(new ZeroResultsException("No media was found", R.string.no_media_found));
					return;
				}
			}

			try {
				callback.onResponse(processed);
			} catch(Throwable t) {
				resolveException(t);
			}

			didFinished = true;

			if(finallyCallback != null) {
				finallyCallback.run();
			}
		});

		return this;
	}

	protected <E> AnilistPage<E> parsePageList(Type childType, String json) throws IOException {
		var pageType = GraphQLParser.getTypeWithGenerics(AnilistPage.class, childType);
		return new GraphQLAdapter<AnilistPage<E>>(pageType).parseFirst(json);
	}

	public AnilistQuery<T> catchExceptions(ResponseCallback<Throwable> callback) {
		this.exceptionCallback = callback;
		resolveException(e);
		return this;
	}

	public AnilistQuery<T> onFinally(Runnable callback) {
		if(didFinished) {
			callback.run();
		}

		this.finallyCallback = callback;
		return this;
	}

	private synchronized void resolveException(Throwable e) {
		if(e == null) return;
		this.didFinished = true;
		this.e = e;

		if(exceptionCallback != null) {
			exceptionCallback.onResponse(e);
		}

		if(finallyCallback != null) {
			finallyCallback.run();
		}
	}

	public interface ResponseCallback<T> {
		void onResponse(T response);
	}

	public enum MediaSort {
		SCORE,
		SCORE_DESC,
		POPULARITY,
		POPULARITY_DESC,
		TRENDING,
		TRENDING_DESC,
		UPDATED_AT,
		UPDATED_AT_DESC,
		SEARCH_MATCH,
		FAVOURITES,
		FAVOURITES_DESC
	}
}