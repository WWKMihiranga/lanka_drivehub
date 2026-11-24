package lk.drivehub.billing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** PayHere hashing as documented: UPPER(MD5(... + UPPER(MD5(secret)))). */
class PayHereSignatureTests {

	final PayHereGateway gateway = new PayHereGateway(new PayHereGateway.Props("1211149", "secret-xyz", true, "r", "c", "n"));

	@Test
	void checkoutHashMatchesTheDocumentedFormula() {
		String expected = PayHereGateway.md5("1211149" + "order-1" + "13000.00" + "LKR" + PayHereGateway.md5("secret-xyz"));
		assertThat(PayHereGateway.checkoutHash("1211149", "order-1", PayHereGateway.format(new BigDecimal("13000")), "LKR", "secret-xyz"))
			.isEqualTo(expected)
			.matches("[0-9A-F]{32}");
	}

	@Test
	void acceptsOnlyCorrectlySignedNotifications() {
		Map<String, String> p = new HashMap<>(Map.of("merchant_id", "1211149", "order_id", "order-1", "payhere_amount", "13000.00",
				"payhere_currency", "LKR", "status_code", "2"));
		p.put("md5sig", PayHereGateway.md5("1211149order-113000.00LKR2" + PayHereGateway.md5("secret-xyz")));
		assertThat(gateway.validNotification(p)).isTrue();
		p.put("payhere_amount", "1.00");
		assertThat(gateway.validNotification(p)).isFalse();
	}

	@Test
	void mapsPayHereMethods() {
		assertThat(PayHereGateway.method("VISA")).isEqualTo("card");
		assertThat(PayHereGateway.method("EZCASH")).isEqualTo("ezcash");
	}
}
