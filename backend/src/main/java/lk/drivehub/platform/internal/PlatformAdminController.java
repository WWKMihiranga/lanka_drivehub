package lk.drivehub.platform.internal;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.platform.internal.PlatformAdminService.PlanForm;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin")
@RestController
class PlatformAdminController {

	private final PlatformAdminService service;
	private final AuditTrail audit;

	PlatformAdminController(PlatformAdminService service, AuditTrail audit) {
		this.service = service;
		this.audit = audit;
	}

	@Operation(summary = "Subscription plans (0 = unlimited)")
	@GetMapping("/admin/plans")
	List<PlanForm> plans(@AuthenticationPrincipal CurrentUser user) {
		user.requireAdmin();
		return service.plans();
	}

	@Operation(summary = "Save subscription plans (new values apply to new billing periods)")
	@PutMapping("/admin/plans")
	List<PlanForm> savePlans(@AuthenticationPrincipal CurrentUser user, @RequestBody List<PlanForm> plans) {
		user.requireAdmin();
		return service.savePlans(plans);
	}

	@Operation(summary = "Licence rule library: platform defaults in effect today")
	@GetMapping("/admin/licence-rules")
	Map<String, Number> rules(@AuthenticationPrincipal CurrentUser user) {
		user.requireAdmin();
		return service.licenceRules();
	}

	@Operation(summary = "Change platform defaults (effective today; history is kept)")
	@PutMapping("/admin/licence-rules")
	Map<String, Number> saveRules(@AuthenticationPrincipal CurrentUser user, @RequestBody Map<String, Integer> values) {
		user.requireAdmin();
		return service.saveLicenceRules(values);
	}

	@Operation(summary = "One school's exceptions to the licence rule library")
	@GetMapping("/admin/schools/{schoolId}/licence-rules")
	List<PlatformAdminService.SchoolRule> schoolRules(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId) {
		user.requireAdmin();
		return service.schoolRules(schoolId);
	}

	@Operation(summary = "Set (a number) or remove (null) a school's own value for each rule, effective today")
	@PutMapping("/admin/schools/{schoolId}/licence-rules")
	List<PlatformAdminService.SchoolRule> saveSchoolRules(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId,
			@RequestBody Map<String, Integer> values) {
		user.requireAdmin();
		return service.saveSchoolRules(schoolId, values);
	}

	@Operation(summary = "Follow up a \"Book a demo\" lead: status and a note")
	@PatchMapping("/admin/leads/{leadId}")
	lk.drivehub.platform.LeadView lead(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID leadId, @RequestBody LeadFollowUp body) {
		user.requireAdmin();
		return service.followUpLead(leadId, body.status(), body.note());
	}

	record LeadFollowUp(String status, String note) {
	}

	@Operation(summary = "Audit log, newest first (optionally one school)")
	@GetMapping("/admin/audit")
	List<AuditTrail.Entry> audit(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) UUID schoolId,
			@RequestParam(defaultValue = "100") int limit) {
		user.requireAdmin();
		return audit.recent(schoolId, limit);
	}
}
