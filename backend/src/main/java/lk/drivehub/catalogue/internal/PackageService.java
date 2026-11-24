package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.catalogue.PackageView;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's Packages page: add, edit, show and hide. Owners only (not front desk), like the other pricing tools. */
@Service
@Transactional
class PackageService {

	static final BigDecimal MAX_PRICE = BigDecimal.valueOf(1_000_000);

	private final TrainingPackageRepository packages;
	private final AuditTrail audit;

	PackageService(TrainingPackageRepository packages, AuditTrail audit) {
		this.packages = packages;
		this.audit = audit;
	}

	PackageView create(CurrentUser user, UUID schoolId, TrainingPackage.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		TrainingPackage.Details d = checked(input);
		int sort = packages.findBySchoolIdInOrderBySortAscIdAsc(List.of(schoolId)).stream().mapToInt(TrainingPackage::sort).max().orElse(-1) + 1;
		TrainingPackage p = packages.saveAndFlush(new TrainingPackage(schoolId, d, sort));
		audit.record("package.create", "package", p.getId(), schoolId, Map.of("name", d.name(), "price", d.price()));
		return p.toView();
	}

	PackageView update(CurrentUser user, UUID schoolId, UUID packageId, TrainingPackage.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		TrainingPackage p = owned(schoolId, packageId);
		TrainingPackage.Details d = checked(input);
		p.update(d);
		audit.record("package.update", "package", packageId, schoolId, Map.of("name", d.name(), "price", d.price()));
		return p.toView();
	}

	/** Hidden packages leave the public profile and can't be enrolled in online; existing students are unaffected. */
	PackageView setVisible(CurrentUser user, UUID schoolId, UUID packageId, boolean visible) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		TrainingPackage p = owned(schoolId, packageId);
		p.setVisible(visible);
		audit.record(visible ? "package.show" : "package.hide", "package", packageId, schoolId, Map.of());
		return p.toView();
	}

	/* ------------------------------------------------------------------ */

	/** Another school's package is "not found" (tenancy convention: 404, not 403). */
	private TrainingPackage owned(UUID schoolId, UUID packageId) {
		return packages.findById(packageId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("package", packageId));
	}

	/** Ranges match the form on the Packages page. */
	private static TrainingPackage.Details checked(TrainingPackage.Details d) {
		String name = d.name() == null ? "" : d.name().strip().replaceAll("\\s+", " ");
		if (name.isEmpty() || name.length() > 120) {
			throw new InvalidParameterException("name", "Enter a package name (up to 120 characters).");
		}
		if (d.cls() == null) {
			throw new InvalidParameterException("cls", "Choose the vehicle class.");
		}
		if (!Set.of("manual", "auto").contains(String.valueOf(d.transmission()))) {
			throw new InvalidParameterException("transmission", "Choose manual or automatic.");
		}
		if (d.lessons() < 1 || d.lessons() > 100) {
			throw new InvalidParameterException("lessons", "Choose 1 to 100 practical lessons.");
		}
		if (d.theoryHours() < 0 || d.theoryHours() > 100) {
			throw new InvalidParameterException("theoryHours", "Choose 0 to 100 theory hours.");
		}
		if (d.durationWeeks() < 1 || d.durationWeeks() > 104) {
			throw new InvalidParameterException("durationWeeks", "Choose 1 to 104 weeks.");
		}
		BigDecimal price = d.price();
		if (price == null || price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0 || price.stripTrailingZeros().scale() > 0) {
			throw new InvalidParameterException("price", "Enter a price from Rs 1 to Rs 1,000,000, in whole rupees.");
		}
		return new TrainingPackage.Details(d.cls(), name, d.transmission(), d.lessons(), d.theoryHours(), d.durationWeeks(), price,
				d.instalments(), d.trialVehicle(), d.popular());
	}
}
