package com.biaruuu.anikazu.extensions.support.cloudstream;

import com.biaruuu.anikazu.extensions.Extension;
import com.biaruuu.anikazu.extensions.ExtensionsManager;

import java.util.Collection;
import java.util.Collections;

public class CloudstreamManager extends ExtensionsManager {

	@Override
	public Extension getExtension(String id) {
		return null;
	}

	@Override
	public Collection<Extension> getAllExtensions() {
		return Collections.emptyList();
	}

	@Override
	public String getName() {
		return "CloudStream";
	}

	@Override
	public String getId() {
		return "CLOUDSTREAM_JAVA";
	}
}