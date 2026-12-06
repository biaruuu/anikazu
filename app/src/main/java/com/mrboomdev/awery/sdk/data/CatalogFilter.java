package com.mrboomdev.awery.sdk.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Calendar;

/**
 * A single search parameter. For example a text query or a page number.
 */
public class CatalogFilter {
	private final Type type;
	private final String id;
	private Object value;

	public enum Type {
		STRING, NUMBER, INTEGER, TOGGLE, DATE, DISABLEABLE
	}

	public enum Disablable {
		CHECKED, UNCHECKED, DISABLED
	}

	public CatalogFilter(@NonNull Type type, @NonNull String id) {
		this(type, id, null);
	}

	public CatalogFilter(@NonNull Type type, @NonNull String id, @Nullable Object value) {
		this.type = type;
		this.id = id;
		this.value = value;
	}

	@NonNull
	public Type getType() {
		return type;
	}

	@NonNull
	public String getId() {
		return id;
	}

	@Nullable
	public Object getValue() {
		return value;
	}

	public void setValue(@Nullable Object value) {
		this.value = value;
	}

	@Nullable
	public String getStringValue() {
		return value == null ? null : value.toString();
	}

	public int getIntegerValue() {
		return value instanceof Number number ? number.intValue() : 0;
	}

	@NonNull
	public Number getNumberValue() {
		return value instanceof Number number ? number : 0;
	}

	public boolean getToggleValue() {
		return value instanceof Boolean bool && bool;
	}

	@NonNull
	public Calendar getDateValue() {
		if(value instanceof Calendar calendar) return calendar;

		var calendar = Calendar.getInstance();
		if(value instanceof Number number) calendar.setTimeInMillis(number.longValue());
		return calendar;
	}

	@NonNull
	public Disablable getDisablableValue() {
		return value instanceof Disablable disablable ? disablable : Disablable.UNCHECKED;
	}
}
