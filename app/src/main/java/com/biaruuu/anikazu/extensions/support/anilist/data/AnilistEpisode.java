package com.biaruuu.anikazu.extensions.support.anilist.data;

import com.biaruuu.anikazu.extensions.data.CatalogEpisode;

public class AnilistEpisode {
	public String thumbnail;

	public CatalogEpisode toCatalogEpisode() {
		return new CatalogEpisode(null, null, thumbnail, null, -1, -1);
	}
}