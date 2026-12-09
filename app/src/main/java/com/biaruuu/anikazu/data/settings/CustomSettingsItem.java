package com.biaruuu.anikazu.data.settings;

import com.biaruuu.anikazu.util.exceptions.UnimplementedException;

public abstract class CustomSettingsItem extends SettingsItem {

	public CustomSettingsItem(SettingsItemType type) {
		this.type = type;
	}

	public void saveValue(Object value) {}

	public Object getSavedValue() {
		return switch(getType()) {
			case BOOLEAN -> getBooleanValue();
			case STRING, SELECT -> getStringValue();
			case MULTISELECT -> getStringSetValue();
			case INT, SELECT_INT -> getIntValue();
			default -> throw new UnimplementedException("Unsupported type: " + getType());
		};
	}
}