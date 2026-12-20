package com.ssa.client.common;

import java.util.Locale;

public final class Text {

	private Text() {
	}

	/** Trims, and turns blank text into null. */
	public static String clean(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	public static String lower(String value) {
		return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
	}

}
