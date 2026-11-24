package lk.drivehub.platform.internal;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/v1/public/leads}: the For Schools "Book a demo" form. */
@Tag(name = "Public")
@RestController
class PublicLeadController {

	private final SalesLeadRepository leads;

	PublicLeadController(SalesLeadRepository leads) {
		this.leads = leads;
	}

	@Operation(summary = "Request a demo (For Schools page)")
	@PostMapping("/public/leads")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	Created create(@Valid @RequestBody LeadRequest req) {
		var lead = leads.save(new SalesLead(req.name().strip(), req.school().strip(), req.phone().replaceAll("[\\s-]", ""),
				req.town().strip()));
		return new Created(lead.getId());
	}

	record LeadRequest(
			@NotBlank @Size(max = 120) String name,
			@NotBlank @Size(max = 160) String school,
			@NotBlank @Pattern(regexp = "^\\+?(?:[0-9][\\s-]?){9,15}$", message = "Enter a valid phone number.") String phone,
			@NotBlank @Size(max = 80) String town) {
	}

	record Created(UUID id) {
	}
}
