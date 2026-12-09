package com.biaruuu.anikazu.extensions.support.miru;

import com.biaruuu.anikazu.extensions.Extension;
import com.biaruuu.anikazu.extensions.ExtensionProvider;
import com.biaruuu.anikazu.extensions.ExtensionsManager;

import java.util.Collection;
import java.util.List;

public class MiruProvider extends ExtensionProvider {
	private final List<Integer> FEATURES = List.of(FEATURE_MEDIA_WATCH, FEATURE_MEDIA_READ);

	public MiruProvider(ExtensionsManager manager, Extension extension) {
		super(manager, extension);
	}

	@Override
	public Collection<Integer> getFeatures() {
		return FEATURES;
	}

	@Override
	public String getName() {
		return null;
	}

	@Override
	public String getId() {
		return null;
	}
}