package lk.drivehub.portal.internal;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.identity.Memberships;
import lk.drivehub.platform.PlanDirectory;
import lk.drivehub.platform.PlanView;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolApplication;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * For Schools "Register your school". The applicant has verified their mobile (signed in by SMS
 * code); they become the pending school's owner and can set it up while the platform team reviews
 * it. It starts on the cheapest plan. Lives in portal because it needs identity (the verified phone),
 * platform (plans) and tenancy.
 */
@Tag(name = "School")
@RestController
class SchoolApplicationController {

	private final SchoolDirectory schools;
	private final PlanDirectory plans;
	private final Memberships memberships;

	SchoolApplicationController(SchoolDirectory schools, PlanDirectory plans, Memberships memberships) {
		this.schools = schools;
		this.plans = plans;
		this.memberships = memberships;
	}

	@Operation(summary = "Register a new driving school (signed in with the owner's mobile)")
	@PostMapping("/me/school-application")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	Map<String, Object> apply(@AuthenticationPrincipal CurrentUser user, @RequestBody Body b) {
		if (user.grants().stream().anyMatch(g -> g.role() == Role.SCHOOL_OWNER)) {
			throw new ConflictException("already-owner", "You already run a school on DriveHub. Sign in to its office instead.");
		}
		String phone = memberships.phoneOf(user.userId())
			.orElseThrow(() -> new UnauthorizedException("phone-needed", "Sign in with your mobile number to register a school."));
		UUID plan = plans.all().stream().min(Comparator.comparing(PlanView::price)).map(PlanView::id).orElseThrow();
		BigDecimal lat = null, lon = null;
		if (b.location() != null && b.location().contains(",")) {
			try {
				String[] p = b.location().split(",", 2);
				lat = new BigDecimal(p[0].strip());
				lon = new BigDecimal(p[1].strip());
			}
			catch (NumberFormatException e) {
				lat = null;
			}
		}
		UUID id = schools.apply(new SchoolApplication(b.name(), b.town(), b.district(), b.dmtReg(), b.phone(), b.languages(), b.ownerName(),
				phone, plan, b.address(), lat, lon, b.hours()));
		var school = schools.byId(id).orElseThrow();
		return Map.of("schoolId", id, "slug", school.slug(), "status", school.status());
	}

	record Body(String name, String town, String district, String dmtReg, String phone, List<String> languages, String ownerName,
			String address, String location, String hours) {
	}
}
