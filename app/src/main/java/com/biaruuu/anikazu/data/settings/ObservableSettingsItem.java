package com.biaruuu.anikazu.data.settings;

import com.biaruuu.anikazu.sdk.util.Callbacks;

public interface ObservableSettingsItem {

	void setNewItemListener(Callbacks.Callback2<SettingsItem, Integer> listener);

	void setRemovalItemListener(Callbacks.Callback2<SettingsItem, Integer> listener);

	void setChangeItemListener(Callbacks.Callback2<SettingsItem, Integer> listener);

	void onNewItem(SettingsItem item, int position);

	void onRemoval(SettingsItem item, int position);

	void onChange(SettingsItem item, int position);
}