package com.biaruuu.anikazu.extensions.support.anilist.data;

import com.biaruuu.anikazu.extensions.data.CatalogTag;

public class AnilistTag {
	public String name, id;
	public String description;
	public boolean isAdult, isMediaSpoiler, isGeneralSpoiler;
	public Integer rank;

	public CatalogTag toCatalogTag() {
		var tag = new CatalogTag();
		tag.setId(id);
		tag.setName(name);
		tag.setDescription(description);
		tag.setIsAdult(isAdult);
		tag.setIsSpoiler(isMediaSpoiler || isGeneralSpoiler);
		return tag;
	}
}