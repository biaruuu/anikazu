package com.biaruuu.anikazu.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.List;

/** Whether an anime has an English dub next to the subtitled version, "Dub | Sub" or "Sub". */
public final class AudioInfo {
	private AudioInfo() {}

	/** Blocking, call it off the main thread. */
	@Nullable
	public static String find(Context context, @Nullable List<String> titles) {
		return KiroDirect.Anikoto.audio(context, titles);
	}
}
