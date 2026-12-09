package com.biaruuu.anikazu.ui.activity.settings;

import com.biaruuu.anikazu.data.settings.SettingsItem;

public interface SettingsDataHandler {
	void onScreenLaunchRequest(SettingsItem item);
	void save(SettingsItem item, Object newValue);
}