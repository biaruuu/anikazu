package com.biaruuu.anikazu.extensions.support.anivexa;

import com.biaruuu.anikazu.extensions.Extension;
import com.biaruuu.anikazu.extensions.ExtensionsManager;

import java.util.Collection;
import java.util.List;

/**
 * Built-in streaming sources. Nothing needs to be installed, all of the sites are scraped by the app itself.
 * They are ported from the open source Anivexa API (https://github.com/walterwhite-69/Anivexa-API).
 */
public class AnivexaManager extends ExtensionsManager {
	public static final String MANAGER_ID = "ANIVEXA";
	public static final String EXTENSION_ID = "com.biaruuu.anikazu.extension.anivexa";

	/** Order matters, it is also the priority used by the automatic fallback. */
	private static final List<StreamSource> SOURCES;

	static {
		var list = new java.util.ArrayList<StreamSource>(List.of(
				new AnimeDunyaSource(),
				new AnimeGgSource(),
				new AnimeHeavenSource()));

		// Ported from KiroApp. They find an episode by its AniList id wherever they can
		list.addAll(KiroProviders.all());
		SOURCES = List.copyOf(list);
	}

	static List<StreamSource> sources() {
		return SOURCES;
	}

	private final Extension extension;

	public AnivexaManager() {
		// The Anivault server sleeps when nobody uses it, wake it up now so the first episode isn't waiting for it
		KiroProviders.warmUp();

		extension = new Extension(this, EXTENSION_ID, "Built-in sources", "1.0");
		extension.setIsLoaded(true);

		// Users never pick a server: one provider asks every built-in site and picks the best stream
		extension.addProvider(new AnivexaAutoProvider(this, extension));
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
