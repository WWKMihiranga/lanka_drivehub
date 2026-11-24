package lk.drivehub.platform;

import java.time.Instant;
import java.util.UUID;

public record LeadView(UUID id, String name, String school, String phone, String town, Instant createdAt, String status, String note) {
}
