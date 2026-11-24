package lk.drivehub.platform;

import java.math.BigDecimal;
import java.util.UUID;

/** A subscription plan. {@code null} limits are unlimited. */
public record PlanView(UUID id, String code, String name, BigDecimal price, Integer maxStudents, int smsPerMonth, Integer maxBranches) {
}
