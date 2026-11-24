package lk.drivehub.shared.persistence;

import java.nio.ByteBuffer;
import java.util.UUID;

/** UUID to BINARY(16) for plain JDBC (JPA maps UUIDs itself). */
public final class UuidBytes {

	private UuidBytes() {
	}

	public static byte[] of(UUID id) {
		return id == null ? null : ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
	}

	public static UUID from(byte[] b) {
		if (b == null) {
			return null;
		}
		ByteBuffer bb = ByteBuffer.wrap(b);
		return new UUID(bb.getLong(), bb.getLong());
	}
}
