package lk.drivehub.shared.domain;

import java.math.BigDecimal;

/** LKR amounts. Stored as DECIMAL(12,2); sent to the UI as plain JSON numbers. */
public final class Money {

	private Money() {
	}

	/** {@code 38500.00 -> 38500}, {@code 99.50 -> 99.50}; never scientific notation. */
	public static BigDecimal forJson(BigDecimal amount) {
		if (amount == null) {
			return null;
		}
		BigDecimal stripped = amount.stripTrailingZeros();
		return stripped.scale() <= 0 ? amount.setScale(0) : stripped;
	}
}
