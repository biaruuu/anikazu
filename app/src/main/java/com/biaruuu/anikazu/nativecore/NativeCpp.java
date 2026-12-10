package com.biaruuu.anikazu.nativecore;

import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * The C++ core (cpp-core/). Every call returns null when the library isn't in the build, and the caller then does
 * the same work in Java, so the app behaves the same without it.
 */
public final class NativeCpp {
	private static final boolean LOADED;

	static {
		boolean loaded;

		try {
			System.loadLibrary("anikazu_cpp");
			loaded = true;
			android.util.Log.i("NativeCpp", "C++ core loaded");
		} catch(Throwable t) {
			loaded = false;
			android.util.Log.i("NativeCpp", "C++ core not available, using Java");
		}

		LOADED = loaded;
	}

	private NativeCpp() {}

	public static boolean isAvailable() {
		return LOADED;
	}

	private static native byte[] shiftSubtitleNative(byte[] text, long offsetMs, boolean srt);

	/** Moves every time of an SRT or VTT text by offsetMs, or null when the C++ core isn't available. */
	@Nullable
	public static String shiftSubtitle(String text, long offsetMs, boolean srt) {
		if(!LOADED) return null;

		try {
			var out = shiftSubtitleNative(text.getBytes(StandardCharsets.UTF_8), offsetMs, srt);
			return out == null ? null : new String(out, StandardCharsets.UTF_8);
		} catch(Throwable t) {
			return null;
		}
	}
}
