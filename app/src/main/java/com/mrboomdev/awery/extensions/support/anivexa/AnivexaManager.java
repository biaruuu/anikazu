package com.mrboomdev.awery.extensions.support.anivexa;

import com.mrboomdev.awery.extensions.Extension;
import com.mrboomdev.awery.extensions.ExtensionsManager;

import java.util.Collection;
import java.util.List;

/**
 * Built-in streaming sources. Nothing needs to be installed, all of the sites are scraped by the app itself.
 * They are ported from the open source Anivexa API (https://github.com/walterwhite-69/Anivexa-API).
 */
public class AnivexaManager extends ExtensionsManager {
	public static final String MANAGER_ID = "ANIVEXA";
	public static final String EXTENSION_ID = "com.mrboomdev.awery.extension.anivexa";

	/** Order matters, it is also the priority used by the automatic fallback. */
	private static final List<StreamSource> SOURCES = List.of(
			new AnimeDunyaSource(),
			new AnimeGgSource(),
			new AnimeHeavenSource());

	private final Extension extension;

	public AnivexaManager() {
		extension = new Extension(this, EXTENSION_ID, "Built-in sources", "1.0");
		extension.setIsLoaded(true);

		// Sub first, so the automatic fallback tries every subbed source before any dubbed one
		for(var audio : List.of("sub", "dub")) {
			for(var source : SOURCES) {
				if(source.supports(audio)) extension.addProvider(new AnivexaProvider(this, extension, source, audio));
			}
		}
	}

	@Override
	public Extension getExtension(String id) {
		return EXTENSION_ID.equals(id) ? extension : null;
	}

	@Override
	public Collection<Extension> getAllExtensions() {
		return List.of(extension);
	}

	@Override
	public String getName() {
		return "Built-in sources";
	}

	@Override
	public String getId() {
		return MANAGER_ID;
	}
}
