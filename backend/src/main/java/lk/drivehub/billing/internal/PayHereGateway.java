package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import lk.drivehub.billing.Billing;
import lk.drivehub.learners.StudentRecord;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * PayHere hosted checkout (https://support.payhere.lk). Enabled with
 * {@code drivehub.payments.gateway=payhere} and {@code drivehub.payments.payhere.*}. Ready for when
 * merchant credentials arrive; until then the local gateway is used.
 */
@Component
@ConditionalOnProperty(name = "drivehub.payments.gateway", havingValue = "payhere")
@EnableConfigurationProperties(PayHereGateway.Props.class)
class PayHereGateway implements PaymentGateway {

	@ConfigurationProperties("drivehub.payments.payhere")
	record Props(String merchantId, String merchantSecret, boolean sandbox, String returnUrl, String cancelUrl, String notifyUrl) {
	}

	static final String NAME = "payhere";

	private final Props props;

	PayHereGateway(Props props) {
		this.props = props;
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public Billing.Checkout begin(Payment payment, StudentRecord payer, String merchantName) {
		String amount = format(payment.amount());
		Map<String, String> f = new LinkedHashMap<>();
		f.put("merchant_id", props.merchantId());
		f.put("return_url", props.returnUrl());
		f.put("cancel_url", props.cancelUrl());
		f.put("notify_url", props.notifyUrl());
		f.put("order_id", payment.getId().toString());
		f.put("items", payment.label() + " · " + merchantName);
		f.put("currency", "LKR");
		f.put("amount", amount);
		String[] names = payer.name().split("\\s+", 2);
		f.put("first_name", names[0]);
		f.put("last_name", names.length > 1 ? names[1] : "");
		f.put("email", payer.email() == null ? "" : payer.email());
		f.put("phone", payer.phone());
		f.put("address", "");
		f.put("city", payer.town());
		f.put("country", "Sri Lanka");
		f.put("hash", checkoutHash(props.merchantId(), payment.getId().toString(), amount, "LKR", props.merchantSecret()));
		String url = props.sandbox() ? "https://sandbox.payhere.lk/pay/checkout" : "https://www.payhere.lk/pay/checkout";
		return new Billing.Checkout(NAME, url, f);
	}

	/** {@code hash = UPPER(MD5(merchant_id + order_id + amount + currency + UPPER(MD5(secret))))}. */
	static String checkoutHash(String merchantId, String orderId, String amount, String currency, String secret) {
		return md5(merchantId + orderId + amount + currency + md5(secret));
	}

	/**
	 * Verifies a notify_url call:
	 * {@code md5sig = UPPER(MD5(merchant_id + order_id + payhere_amount + payhere_currency + status_code + UPPER(MD5(secret))))}.
	 */
	boolean validNotification(Map<String, String> p) {
		String expected = md5(p.getOrDefault("merchant_id", "") + p.getOrDefault("order_id", "") + p.getOrDefault("payhere_amount", "")
				+ p.getOrDefault("payhere_currency", "") + p.getOrDefault("status_code", "") + md5(props.merchantSecret()));
		return props.merchantId().equals(p.get("merchant_id")) && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
				p.getOrDefault("md5sig", "").toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
	}

	/** PayHere method codes to ours. */
	static String method(String payhereMethod) {
		if (payhereMethod == null) {
			return "card";
		}
		return switch (payhereMethod.toUpperCase(Locale.ROOT)) {
			case "EZCASH" -> "ezcash";
			case "LANKAQR", "QR" -> "lankaqr";
			case "BANK", "HNB", "SAMPATH" -> "bank";
			default -> "card";
		};
	}

	static String format(BigDecimal amount) {
		return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
	}

	static String md5(String s) {
		try {
			return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
