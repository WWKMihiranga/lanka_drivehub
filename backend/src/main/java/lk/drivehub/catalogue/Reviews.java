package lk.drivehub.catalogue;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/** Learners' reviews of their school. The caller checks the enrolment is the learner's and they have trained. */
public interface Reviews {

	/** Field names match the frontend's Review type (plus the enrolment it is about). */
	record ReviewView(UUID id, UUID schoolId, UUID enrolmentId, String author, String town, int rating, String text, Instant date,
			VehicleClass cls) {
	}

	/**
	 * Publishes the review and folds it into the school's average rating and review count (which
	 * also hold reviews imported from before the platform). One review per enrolment: 409 otherwise.
	 */
	ReviewView add(UUID schoolId, UUID enrolmentId, String author, String town, int rating, String text, VehicleClass cls);

	List<ReviewView> ofEnrolments(Collection<UUID> enrolmentIds);
}
