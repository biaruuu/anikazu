package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Adapts a provider ported from KiroApp to a source. One lookup answers both sub and dub, so it is shared between them.
 */
final class KiroSource implements StreamSource {
	private static final long KEEP_MS = 4 * 60_000;
	private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();

	private record Entry(long at, CompletableFuture<List<KiroKit.Out>> future) {}

	private final KiroKit.Provider provider;

	KiroSource(KiroKit.Provider provider) {
		this.provider = provider;
	}

	@Override
	public String getKey() {
		return "kiro-" + provider.name().toLowerCase().replace(' ', '-');
	}

	@Override
	public String getTitle() {
		return provider.name();
	}

	@Override
	public boolean supports(String audio) {
		return true;
	}

	@Override
	public List<Episode> getEpisodes(Context context, AniMedia media, String audio) {
		// Episode lists come from AniList and the metadata, these only supply streams
		return List.of();
	}

	@Override
	public List<Stream> getStreams(Context context, AniMedia media, String audio, int number) throws Exception {
		var key = getKey() + ":" + media.id + ":" + number;
		var now = System.currentTimeMillis();
		var entry = CACHE.get(key);

		if(entry == null || now - entry.at() > KEEP_MS || (entry.future().isDone() && entry.future().isCompletedExceptionally())) {
			var future = new CompletableFuture<List<KiroKit.Out>>();
			var fresh = new Entry(now, future);

			if(CACHE.size() > 200) CACHE.clear();
			var previous = CACHE.put(key, fresh);
			entry = fresh;

			try {
				future.complete(provider.resolve(context, KiroKit.request(media, number)));
			} catch(Throwable t) {
				future.completeExceptionally(t);
				CACHE.remove(key, fresh);
				throw t instanceof Exception e ? e : new Exception(t);
			}
		}

		var outs = entry.future().get();
		var result = new java.util.ArrayList<Stream>();

		for(var out : outs) {
			if(out.kind().equals(audio)) result.add(out.stream());
		}

		return result;
	}
}
