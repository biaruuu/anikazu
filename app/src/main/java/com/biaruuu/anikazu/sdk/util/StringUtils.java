package com.biaruuu.anikazu.sdk.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.anikazu.sdk.util.exceptions.InvalidSyntaxException;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class StringUtils {
	private static final String LIST_SEPARATOR = ";;;";
	private static final String[] DATE_FORMATS = {
			"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
			"yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'",
			"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd"
	};

	private StringUtils() {}

	/** @return A clock like text, for example 1:05 or 1:02:03 */
	@NonNull
	public static String formatClock(long millis) {
		var seconds = Math.max(0, millis) / 1000;
		var hours = seconds / 3600;
		var minutes = (seconds % 3600) / 60;

		return hours > 0
				? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds % 60)
				: String.format(Locale.US, "%d:%02d", minutes, seconds % 60);
	}

	/** @return A short human readable duration, for example 85s or 1:30 */
	@NonNull
	public static String formatTimer(long millis) {
		var seconds = Math.max(0, millis) / 1000;
		return seconds < 60 ? seconds + "s" : formatClock(millis);
	}

	@NonNull
	public static String listToUniqueString(@Nullable Collection<String> list) {
		// Wrapped in separators, so that a single item can be found with LIKE '%;;;item;;;%'
		if(list == null || list.isEmpty()) return "";
		return LIST_SEPARATOR + String.join(LIST_SEPARATOR, list) + LIST_SEPARATOR;
	}

	@NonNull
	public static List<String> uniqueStringToList(@Nullable String value) {
		var result = new ArrayList<String>();
		if(value == null || value.isEmpty()) return result;

		for(var item : value.split(LIST_SEPARATOR)) {
			if(!item.isEmpty()) result.add(item);
		}

		return result;
	}

	/**
	 * Builds a list of arguments for a GraphQL query, for example {@code type: ANIME, page: 2}.
	 * Values are written as is, strings must be quoted by a caller.
	 */
	@NonNull
	public static String mapToJson(@NonNull Map<String, ?> map) {
		var builder = new StringBuilder();

		for(var entry : map.entrySet()) {
			if(builder.length() > 0) builder.append(", ");
			builder.append(entry.getKey()).append(": ").append(entry.getValue());
		}

		return builder.toString();
	}

	/**
	 * @throws InvalidSyntaxException when a date has an unknown format
	 */
	@NonNull
	public static Date parseDate(@Nullable String date) {
		if(date == null) throw new InvalidSyntaxException("Date is null");

		for(var pattern : DATE_FORMATS) {
			try {
				var format = new SimpleDateFormat(pattern, Locale.US);
				format.setTimeZone(TimeZone.getTimeZone("UTC"));
				return format.parse(date);
			} catch(ParseException ignored) {}
		}

		throw new InvalidSyntaxException("Unknown date format: " + date);
	}

	/** @return null if a value isn't a constant of the enum */
	@Nullable
	public static <E extends Enum<E>> E parseEnum(@Nullable String value, @NonNull Class<E> enumClass) {
		if(value == null) return null;

		for(var constant : enumClass.getEnumConstants()) {
			if(constant.name().equalsIgnoreCase(value.trim())) return constant;
		}

		return null;
	}

	@NonNull
	public static <E extends Enum<E>> E parseEnum(@Nullable String value, @NonNull E defaultValue) {
		var parsed = parseEnum(value, defaultValue.getDeclaringClass());
		return parsed != null ? parsed : defaultValue;
	}
}
