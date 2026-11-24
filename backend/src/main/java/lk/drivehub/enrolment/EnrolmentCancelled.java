package lk.drivehub.enrolment;

import java.util.UUID;

/** Published synchronously when the school cancels an enrolment; scheduling cancels its upcoming events. */
public record EnrolmentCancelled(UUID enrolmentId, UUID schoolId, UUID studentId) {
}
