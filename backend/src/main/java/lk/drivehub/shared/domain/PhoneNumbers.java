package lk.drivehub.shared.domain;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Sri Lankan mobile numbers. Stored as E.164 ({@code +94771234567}); shown the way the UI writes
 * them ({@code 077 123 4567}). Accepts {@code 0771234567}, {@code 771234567}, {@code +94 77 123 4567}...
 */
public final class PhoneNumbers {

	private static final Pattern MOBILE = Pattern.compile("^7\\d{8}$");

	private PhoneNumbers() {
	}

	/** E.164 form of a Sri Lankan mobile number, or empty if it isn't one. */
	public static Optional<String> normalizeMobile(String input) {
		if (input == null) {
			return Optional.empty();
		}
		String digits = input.replaceAll("[\\s()-]", "");
		if (digits.startsWith("+94")) {
			digits = digits.substring(3);
		}
		else if (digits.startsWith("0094")) {
			digits = digits.substring(4);
		}
		else if (digits.startsWith("94") && digits.length() == 11) {
			digits = digits.substring(2);
		}
		else if (digits.startsWith("0")) {
			digits = digits.substring(1);
		}
		return MOBILE.matcher(digits).matches() ? Optional.of("+94" + digits) : Optional.empty();
	}

	/** {@code +94771234567 -> 077 123 4567}; anything else is returned unchanged. */
	public static String display(String e164) {
		if (e164 == null || !e164.startsWith("+94") || e164.length() != 12) {
			return e164;
		}
		String local = "0" + e164.substring(3);
		return local.substring(0, 3) + " " + local.substring(3, 6) + " " + local.substring(6);
	}
}
