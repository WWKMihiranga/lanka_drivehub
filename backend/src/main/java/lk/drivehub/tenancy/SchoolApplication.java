package lk.drivehub.tenancy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * "Register your school": a new school applies. It is created {@code pending} (not listed) with
 * its first branch, and the applicant becomes its owner straight away, so they can add instructors,
 * vehicles and packages while the platform team reviews the application.
 */
public record SchoolApplication(String name, String town, String district, String dmtReg, String phone, List<String> languages,
		String ownerName, String ownerPhoneE164, UUID planId, String branchAddress, BigDecimal lat, BigDecimal lon, String hours) {
}
