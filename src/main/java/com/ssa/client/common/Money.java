package com.ssa.client.common;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

public final class Money {

	private Money() {
	}

	/** For example ₹1,00,000.00 */
	public static String format(BigDecimal amount) {
		return NumberFormat.getCurrencyInstance(Locale.of("en", "IN")).format(amount);
	}

}
