package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import lk.drivehub.catalogue.Reviews;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class JpaReviews implements Reviews {

	private final ReviewRepository reviews;
	private final SchoolDirectory schools;

	JpaReviews(ReviewRepository reviews, SchoolDirectory schools) {
		this.reviews = reviews;
		this.schools = schools;
	}

	@Override
	public ReviewView add(UUID schoolId, UUID enrolmentId, String author, String town, int rating, String text, VehicleClass cls) {
		if (rating < 1 || rating > 5) {
			throw new InvalidParameterException("rating", "Choose 1 to 5 stars.");
		}
		String body = text == null ? "" : text.strip();
		if (body.length() < 10 || body.length() > 1000) {
			throw new InvalidParameterException("text", "Write 10 to 1,000 characters about your lessons.");
		}
		if (reviews.existsByEnrolmentId(enrolmentId)) {
			throw new ConflictException("already-reviewed", "You've already reviewed this course.");
		}
		Review r = reviews.saveAndFlush(new Review(schoolId, enrolmentId, author, town, rating, body, cls));
		var school = schools.byId(schoolId).orElseThrow(() -> new NotFoundException("school", schoolId));
		int count = school.reviewCount() + 1;
		BigDecimal sum = school.rating().multiply(BigDecimal.valueOf(school.reviewCount())).add(BigDecimal.valueOf(rating));
		schools.recordRating(schoolId, sum.divide(BigDecimal.valueOf(count), 1, RoundingMode.HALF_UP), count);
		return r.toView();
	}

	@Override
	@Transactional(readOnly = true)
	public List<ReviewView> ofEnrolments(Collection<UUID> enrolmentIds) {
		return enrolmentIds.isEmpty() ? List.of() : reviews.findByEnrolmentIdIn(enrolmentIds).stream().map(Review::toView).toList();
	}
}
