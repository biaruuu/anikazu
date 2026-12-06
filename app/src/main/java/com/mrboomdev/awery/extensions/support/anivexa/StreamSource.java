package com.mrboomdev.awery.extensions.support.anivexa;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A streaming site that is scraped by the app itself. Every method does blocking network calls.
 */
interface StreamSource {

	/** An unique, stable key. It is a part of the provider id. */
	String getKey();

	String getTitle();

	boolean supports(String audio);

	/**
	 * @return Episodes numbered the same way as in AniList. Sorted by a number.
	 */
	List<Episode> getEpisodes(Context context, AniMedia media, String audio) throws Exception;

	/**
	 * @param number An episode number as in AniList
	 */
	List<Stream> getStreams(Context context, AniMedia media, String audio, int number) throws Exception;

	record Episode(int number, String title, @Nullable String image) {}

	record Subtitle(String title, String url) {}

	/**
	 * @param type "hls" or "mp4"
	 */
	record Stream(String title, String url, String type, Map<String, String> headers, List<Subtitle> subtitles) {}
}
