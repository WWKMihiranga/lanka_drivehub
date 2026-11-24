package lk.drivehub.devdata;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Stable UUIDs for demo records, derived from the frontend's readable ids ("sch-01", "ins-02"),
 * so a re-seeded database gets the same ids and later phases can refer to them.
 */
public final class DemoIds {

	private DemoIds() {
	}

	public static UUID of(String demoId) {
		return UUID.nameUUIDFromBytes(("drivehub-demo/" + demoId).getBytes(StandardCharsets.UTF_8));
	}
}
