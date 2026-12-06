package com.mrboomdev.awery.sdk.util;

import androidx.annotation.NonNull;

import java.util.Objects;

public class FancyVersion implements Comparable<FancyVersion> {
	private final String version;
	private final int[] parts;

	public FancyVersion(@NonNull String version) {
		this.version = version;

		var core = version.split("[-+]")[0].split("\\.");
		parts = new int[core.length];

		for(int i = 0; i < core.length; i++) {
			try {
				parts[i] = Integer.parseInt(core[i].replaceAll("\\D", ""));
			} catch(NumberFormatException e) {
				parts[i] = 0;
			}
		}
	}

	@Override
	public int compareTo(@NonNull FancyVersion other) {
		for(int i = 0; i < Math.max(parts.length, other.parts.length); i++) {
			int a = i < parts.length ? parts[i] : 0;
			int b = i < other.parts.length ? other.parts[i] : 0;
			if(a != b) return Integer.compare(a, b);
		}

		return 0;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof FancyVersion other && compareTo(other) == 0;
	}

	@Override
	public int hashCode() {
		return Objects.hash(version);
	}

	@NonNull
	@Override
	public String toString() {
		return version;
	}
}
