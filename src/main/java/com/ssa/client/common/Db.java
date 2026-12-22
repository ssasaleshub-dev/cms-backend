package com.ssa.client.common;

import java.util.function.Supplier;

import org.springframework.dao.DuplicateKeyException;

public final class Db {

	private Db() {
	}

	/** Runs a write, turning a duplicate name into a clear message. */
	public static <T> T unique(Supplier<T> write, String message) {
		try {
			return write.get();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.conflict(message);
		}
	}

}
