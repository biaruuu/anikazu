package com.biaruuu.anikazu.nativecore;

import androidx.annotation.Nullable;

/**
 * The Rust core (rust-core/). Everything has a Java fallback at the call site, so when the library isn't in the build
 * (for example a local build without the Android NDK) the app works the same, only a little slower.
 */
public final class NativeCore {
	private static final boolean LOADED;

	static {
		boolean loaded;

		try {
			System.loadLibrary("anikazu_core");
			loaded = true;
		} catch(Throwable t) {
			loaded = false;
		}

		LOADED = loaded;
	}

	private NativeCore() {}

	public static boolean isAvailable() {
		return LOADED;
	}

	private static native String rankStreamsNative(String spec);
	private static native int seasonMatchNative(String a, String b);

	/**
	 * @param spec rows of "audio,height,latencyMs,hls" separated by ";", audio is 0 for sub and 1 for dub
	 * @return the row indices, best first, or null when the Rust core isn't available
	 */
	@Nullable
	public static int[] rankStreams(String spec, int count) {
		if(!LOADED || count == 0) return null;

		try {
			var text = rankStreamsNative(spec);
			if(text == null || text.isEmpty()) return null;

			var parts = text.split(",");
			if(parts.length != count) return null;

			var order = new int[count];
			for(int i = 0; i < count; i++) order[i] = Integer.parseInt(parts[i]);
			return order;
		} catch(Throwable t) {
			return null;
		}
	}

	/** 0 to 100 for how well a show title fits a site's page name, or -1 when the Rust core isn't available. */
	public static int seasonMatch(String title, String siteName) {
		if(!LOADED) return -1;

		try {
			return seasonMatchNative(title, siteName);
		} catch(Throwable t) {
			return -1;
		}
	}
}
