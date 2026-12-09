package com.mrboomdev.awery.ui;

import androidx.core.content.FileProvider;

/** Hands the library picture to other apps. A subclass so it never clashes with another FileProvider in the manifest. */
public class ShareFileProvider extends FileProvider {}
