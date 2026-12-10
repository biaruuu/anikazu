package com.biaruuu.anikazu.extensions;

import static com.biaruuu.anikazu.util.NiceUtils.stream;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.anikazu.app.AweryApp;
import com.biaruuu.anikazu.data.Constants;
import com.biaruuu.anikazu.extensions.support.anilist.AnilistProvider;
import com.biaruuu.anikazu.extensions.support.anivexa.AnivexaManager;
import com.biaruuu.anikazu.extensions.support.js.JsManager;
import com.biaruuu.anikazu.extensions.support.yomi.aniyomi.AniyomiManager;
import com.biaruuu.anikazu.util.NiceUtils;

import java.util.Collection;
import java.util.List;

import java9.util.Objects;
import java9.util.stream.StreamSupport;

public class ExtensionsFactory {
	private static final String TAG = "ExtensionsFactory";
	private static final List<ExtensionsManager> managers = List.of(
			// Built-in streaming servers. Works out of the box, no extensions needed
			new AnivexaManager(),
			// Aniyomi and JS extensions are turned off: the app gets everything from AniList, TMDB, Kitsu and the built-in servers
			//new AniyomiManager(),
			//new TachiyomiManager(), // We doesn't support manga reading at the moment so we can just disable it for now
			//new CloudstreamManager(),
			//new MiruManager(),
			//new JsManager()
			);

	public static void init(@NonNull Application context) {
		for(var manager : managers) {
			manager.loadAllExtensions(context);
		}

		var failedExtensions = stream(managers)
				.map(manager -> manager.getExtensions(Extension.FLAG_ERROR))
				.flatMap(NiceUtils::stream)
				.filter(extension -> !Objects.equals(extension.getErrorTitle(), Extension.DISABLED_ERROR))
				.toList();

		if(!failedExtensions.isEmpty()) {
			Log.e(TAG, "");
			Log.e(TAG, Constants.LOGS_SEPARATOR);

			for(var extension : failedExtensions) {
				if(extension.getError() != null) Log.e(TAG, extension.getErrorTitle(), extension.getError());
				else Log.e(TAG, extension.getErrorTitle());

				Log.e(TAG, Constants.LOGS_SEPARATOR);
			}

			var text = "Failed to load " + failedExtensions.size() + " extension(s)";

			Log.e(TAG, "");
			Log.e(TAG, text);
			// Only logged: broken extensions are usually ones the user never uses, so no popup on every launch
		}
	}

	@SuppressWarnings("unchecked")
	public static <T extends ExtensionsManager> T getManager(Class<T> clazz) {
		return (T) stream(managers)
				.filter(manager -> manager.getClass() == clazz)
				.findFirst().orElseThrow();
	}

	@Nullable
	public static ExtensionProvider getExtensionProvider(int extensionFlags, @NonNull String id) {
		if(id.contains(";;;")) {
			var parts = id.split(";;;");

			//TODO: When js extensions will be fully done remove this shit from the code
			if(parts[0].equals(JsManager.MANAGER_ID) && parts[1].equals(Constants.ANILIST_EXTENSION_ID)) {
				return AnilistProvider.getInstance();
			}

			var manager = stream(managers)
					.filter(m -> m.getId().equals(parts[0]))
					.findAny().orElse(null);

			// Saved items from a turned off manager (Aniyomi, JS) just have no provider now
			var extension = manager == null ? null : manager.getExtension(parts[1]);

			if(extension == null) {
				return null;
			}

			return extension.getProviders().get(0);
		}

		return stream(getExtensions(extensionFlags))
				.map(Extension::getProviders)
				.flatMap(NiceUtils::stream)
				.filter(provider -> id.equals(provider.getId()))
				.findAny().orElse(null);
	}

	@NonNull
	public static Collection<Extension> getExtensions(int flags) {
		return stream(managers)
				.map(manager -> manager.getExtensions(flags))
				.flatMap(StreamSupport::stream).toList();
	}
}