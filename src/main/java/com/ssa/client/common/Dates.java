package com.ssa.client.common;

import java.time.LocalDate;
import java.time.ZoneId;

public final class Dates {

	/** The business runs on Indian time, wherever the server is. */
	public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

	private Dates() {
	}

	public static LocalDate today() {
		return LocalDate.now(ZONE);
	}

	public static LocalDate orEarliest(LocalDate date) {
		return date == null ? LocalDate.of(1900, 1, 1) : date;
	}

	public static LocalDate orLatest(LocalDate date) {
		return date == null ? LocalDate.of(9999, 12, 31) : date;
	}

	public static void notInFuture(LocalDate date, String what) {
		if (date.isAfter(today())) {
			throw ApiException.badRequest(what + " cannot be in the future");
		}
	}

}
