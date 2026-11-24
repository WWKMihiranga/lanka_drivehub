package lk.drivehub.platform;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/**
 * The licence rule library (frontend LICENCE_RULES; admin "Licence rules" page). Most specific
 * row wins: school + class, then school, then class, then the platform default; within that,
 * the latest {@code effective_from} on or before the date.
 */
public interface LicenceRules {

	String MEDICAL_VALID_MONTHS = "medicalValidMonths";
	String PERMIT_VALID_MONTHS = "permitValidMonths";
	String MIN_WAIT_AFTER_PERMIT_MONTHS = "minWaitAfterPermitMonths";
	String MIN_AGE_TRIAL = "minAgeTrial";
	String MIN_AGE_WRITTEN = "minAgeWritten";
	String WRITTEN_RETAKE_FEE = "writtenRetakeFee";
	String MAX_WRITTEN_ATTEMPTS = "maxWrittenAttempts";
	String NOVICE_MONTHLY_CAP = "noviceMonthlyCap";

	int intValue(String key, UUID schoolId, VehicleClass cls, LocalDate on);

	/** All platform defaults in effect on a date (admin page, frontend rule hints). */
	Map<String, Number> defaults(LocalDate on);
}
