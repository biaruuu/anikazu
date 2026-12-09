package com.biaruuu.anikazu.sdk;

import com.biaruuu.anikazu.sdk.util.FancyVersion;

import org.jetbrains.annotations.NotNull;

public abstract class PlatformApi {
	private static PlatformApi instance;

	public static void setInstance(PlatformApi api) {
		instance = api;
	}

	public static PlatformApi getInstance() {
		if(instance == null) throw new IllegalStateException("PlatformApi isn't set yet!");
		return instance;
	}

	public abstract boolean isRequirementMet(@NotNull String requirement);

	public abstract FancyVersion getAppVersion();

	public abstract @NotNull String getAppName();

	public abstract FancyVersion getJvmLibraryVersion();

	public abstract boolean isBeta();
}
