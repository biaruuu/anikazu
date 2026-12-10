package com.biaruuu.anikazu.ui.activity.player;

import android.content.Context;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Downloads a text subtitle file to the phone before playback, so it is ready when the video starts and does not
 * depend on the network while watching, and moves its times by the caption timing chosen in Settings.
 */
final class SubtitleShift {
	private static final Pattern TIME = Pattern.compile("(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{3})");

	private SubtitleShift() {}

	/** Blocking. Null when anything goes wrong, the caller then uses the original address. */
	@Nullable
	static File fetch(Context context, String url, boolean srt, long offsetMs, Map<String, String> headers) {
		try {
			var connection = (HttpURLConnection) new URL(url).openConnection();
			connection.setConnectTimeout(2500);
			connection.setReadTimeout(3500);
			connection.setInstanceFollowRedirects(true);
			for(var header : headers.entrySet()) connection.setRequestProperty(header.getKey(), header.getValue());
			if(connection.getResponseCode() / 100 != 2) return null;

			var out = new ByteArrayOutputStream();

			try(var in = connection.getInputStream()) {
				var buffer = new byte[16 * 1024];
				int read;

				while((read = in.read(buffer)) > 0) {
					out.write(buffer, 0, read);
					if(out.size() > 4 * 1024 * 1024) return null;
				}
			}

			var text = new String(out.toByteArray(), StandardCharsets.UTF_8);
			if(text.startsWith("﻿")) text = text.substring(1);

			if(offsetMs != 0) {
				var fast = com.biaruuu.anikazu.nativecore.NativeCpp.shiftSubtitle(text, offsetMs, srt);

				if(fast != null) {
					text = fast;
				} else {
					var builder = new StringBuilder(text.length());

					for(var line : text.split("\\r?\\n", -1)) {
						builder.append(line.contains("-->") ? shiftLine(line, offsetMs, srt) : line).append('\n');
					}

					text = builder.toString();
				}
			}

			var dir = new File(context.getCacheDir(), "subs");
			//noinspection ResultOfMethodCallIgnored
			dir.mkdirs();

			var file = new File(dir, Integer.toHexString(url.hashCode()) + "_" + offsetMs + (srt ? ".srt" : ".vtt"));

			try(var fileOut = new FileOutputStream(file)) {
				fileOut.write(text.getBytes(StandardCharsets.UTF_8));
			}

			return file;
		} catch(Throwable t) {
			return null;
		}
	}

	private static String shiftLine(String line, long offsetMs, boolean srt) {
		var matcher = TIME.matcher(line);
		var result = new StringBuilder();

		while(matcher.find()) {
			var hours = matcher.group(1) == null ? 0 : Long.parseLong(matcher.group(1));
			var total = ((hours * 60 + Long.parseLong(matcher.group(2))) * 60 + Long.parseLong(matcher.group(3))) * 1000
					+ Long.parseLong(matcher.group(4)) + offsetMs;

			if(total < 0) total = 0;

			matcher.appendReplacement(result, String.format(Locale.US, srt ? "%02d:%02d:%02d,%03d" : "%02d:%02d:%02d.%03d",
					total / 3600000, total / 60000 % 60, total / 1000 % 60, total % 1000));
		}

		matcher.appendTail(result);
		return result.toString();
	}
}
