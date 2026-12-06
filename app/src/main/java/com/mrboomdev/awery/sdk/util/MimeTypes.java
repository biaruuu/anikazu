package com.mrboomdev.awery.sdk.util;

import androidx.annotation.NonNull;

public enum MimeTypes {
	ANY("*/*"),
	TEXT("text/plain"),
	JSON("application/json"),
	JS("application/javascript"),
	APK("application/vnd.android.package-archive"),
	FORM("application/x-www-form-urlencoded");

	private final String mime;

	MimeTypes(String mime) {
		this.mime = mime;
	}

	/** @return The actual mime type, for example "application/json" */
	@NonNull
	@Override
	public String toString() {
		return mime;
	}
}
