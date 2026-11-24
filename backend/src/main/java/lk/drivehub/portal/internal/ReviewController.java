package lk.drivehub.portal.internal;

import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.catalogue.Reviews;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.learners.Learners;
import lk.drivehub.scheduling.Calendar;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Student app "Review your school": after at least one completed lesson (or a finished course), once
 * per enrolment. Published at once under "first name + initial" and the student's town.
 */
@Tag(name = "Student")
@RestController
class ReviewController {

	private final Enrolments enrolments;
	private final Calendar calendar;
	private final Learners learners;
	private final PackageDirectory packages;
	private final Reviews reviews;

	ReviewController(Enrolments enrolments, Calendar calendar, Learners learners, PackageDirectory packages, Reviews reviews) {
		this.enrolments = enrolments;
		this.calendar = calendar;
		this.learners = learners;
		this.packages = packages;
		this.reviews = reviews;
	}

	@Operation(summary = "Review the school of one of my courses")
	@PostMapping("/me/enrolments/{enrolmentId}/review")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	Reviews.ReviewView review(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID enrolmentId, @RequestBody Body b) {
		UUID studentId = user.requireStudent();
		EnrolmentView e = enrolments.byId(enrolmentId).filter(x -> x.studentId().equals(studentId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
		boolean trained = "completed".equals(e.status())
				|| calendar.ofEnrolments(Set.of(enrolmentId)).stream().anyMatch(ev -> "lesson".equals(ev.type()) && "completed".equals(ev.status()));
		if (!trained) {
			throw new BusinessRuleException("too-early", "You can review your school after your first lesson.");
		}
		var student = learners.byId(studentId).orElseThrow(() -> new NotFoundException("student", studentId));
		var pkg = packages.byId(e.packageId()).orElseThrow(() -> new NotFoundException("package", e.packageId()));
		return reviews.add(e.schoolId(), enrolmentId, author(student.name()), student.town(), b.rating() == null ? 0 : b.rating(), b.text(),
				pkg.cls());
	}

	/** "Dilini Fernando" -> "Dilini F." */
	static String author(String name) {
		String[] parts = name.strip().split("\\s+");
		return parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
	}

	record Body(Integer rating, String text) {
	}
}
