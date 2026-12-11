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

	/** Blocking. Null only when the file could not be loaded at all, the caller then plays the original address. */
	@Nullable
	static File fetch(Context context, String url, String kind, long offsetMs, Map<String, String> headers) {
		try {
			var dir = new File(context.getCacheDir(), "subs");
			//noinspection ResultOfMethodCallIgnored
			dir.mkdirs();

			// The original is kept, so changing the timing later never needs the network again
			var raw = new File(dir, "raw_" + Integer.toHexString(url.hashCode()) + ".txt");
			String text = null;

			if(raw.exists() && raw.length() > 0) {
				text = new String(java.nio.file.Files.readAllBytes(raw.toPath()), StandardCharsets.UTF_8);
			} else {
				// A slow server used to make this fail once, and the captions then played with the old timing
				for(int attempt = 0; attempt < 3 && text == null; attempt++) text = download(url, headers);
				if(text == null) return null;

				try(var rawOut = new FileOutputStream(raw)) {
					rawOut.write(text.getBytes(StandardCharsets.UTF_8));
				}
			}

			if(text.startsWith("\uFEFF")) text = text.substring(1);

			if(offsetMs != 0) {
				if(kind.equals("ass")) {
					text = shiftAss(text, offsetMs);
				} else {
					var srt = kind.equals("srt");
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
			}

			var file = new File(dir, Integer.toHexString(url.hashCode()) + "_" + offsetMs + "." + kind);

			try(var fileOut = new FileOutputStream(file)) {
				fileOut.write(text.getBytes(StandardCharsets.UTF_8));
			}

			return file;
		} catch(Throwable t) {
			return null;
		}
	}

	@Nullable
	private static String download(String url, Map<String, String> headers) {
		try {
			var connection = (HttpURLConnection) new URL(url).openConnection();
			connection.setConnectTimeout(4000);
			connection.setReadTimeout(6000);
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

			return new String(out.toByteArray(), StandardCharsets.UTF_8);
		} catch(Throwable t) {
			return null;
		}
	}

	/** ASS and SSA: "Dialogue: layer,start,end,..." with times like 0:01:02.34 (hundredths). */
	private static String shiftAss(String text, long offsetMs) {
		var builder = new StringBuilder(text.length());

		for(var line : text.split("\\r?\\n", -1)) {
			if(line.startsWith("Dialogue:")) {
				var parts = line.split(",", 10);

				if(parts.length >= 10) {
					parts[1] = shiftAssTime(parts[1], offsetMs);
					parts[2] = shiftAssTime(parts[2], offsetMs);
					line = String.join(",", parts);
				}
			}

			builder.append(line).append('\n');
		}

		return builder.toString();
	}

	private static String shiftAssTime(String time, long offsetMs) {
		var m = Pattern.compile("^\\s*(\\d+):(\\d{2}):(\\d{2})[.](\\d{2})\\s*$").matcher(time);
		if(!m.matches()) return time;

		var total = ((Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2))) * 60 + Long.parseLong(m.group(3))) * 1000
				+ Long.parseLong(m.group(4)) * 10 + offsetMs;
		if(total < 0) total = 0;

		return String.format(Locale.US, "%d:%02d:%02d.%02d", total / 3600000, total / 60000 % 60, total / 1000 % 60, total % 1000 / 10);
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
