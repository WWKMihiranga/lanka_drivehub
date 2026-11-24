package lk.drivehub.learners.internal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * NIC protection: AES-256-GCM ciphertext (random 12-byte IV prepended), an HMAC-SHA256 of the
 * normalised NIC for duplicate checks, and a masked display form ({@code 2004123••••5}).
 * The key ({@code drivehub.pii.key}, base64, 32 bytes) lives outside the database.
 */
@Component
class NicProtector {

	private final SecretKeySpec aes;
	private final SecretKeySpec hmac;
	private final SecureRandom random = new SecureRandom();

	NicProtector(@Value("${drivehub.pii.key}") String base64Key) {
		byte[] key = Base64.getDecoder().decode(base64Key);
		if (key.length != 32) {
			throw new IllegalStateException("drivehub.pii.key must be 32 bytes (base64)");
		}
		this.aes = new SecretKeySpec(key, "AES");
		this.hmac = new SecretKeySpec(("nic:" + base64Key).getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	static String normalise(String nic) {
		return nic.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
	}

	byte[] encrypt(String nic) {
		try {
			byte[] iv = new byte[12];
			random.nextBytes(iv);
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, aes, new GCMParameterSpec(128, iv));
			byte[] ct = c.doFinal(normalise(nic).getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	String decrypt(byte[] data) {
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.DECRYPT_MODE, aes, new GCMParameterSpec(128, data, 0, 12));
			return new String(c.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	String hash(String nic) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(hmac);
			return HexFormat.of().formatHex(mac.doFinal(normalise(nic).getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** Keeps all but the last five characters, masks four, keeps the last: 200412345678 -> 2004123••••8. */
	static String mask(String nic) {
		String n = normalise(nic);
		if (n.length() < 6) {
			return "••••";
		}
		return n.substring(0, n.length() - 5) + "••••" + n.substring(n.length() - 1);
	}
}
