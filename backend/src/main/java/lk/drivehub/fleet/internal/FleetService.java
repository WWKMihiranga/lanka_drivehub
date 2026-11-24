package lk.drivehub.fleet.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import lk.drivehub.fleet.Fleet;
import lk.drivehub.fleet.VehicleView;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class FleetService implements Fleet {

	/** Sri Lankan plates: "WP CAB-4521", "CP 64-1234", "253-4567". Letters, digits, spaces and hyphens. */
	private static final Pattern REG = Pattern.compile("[A-Z0-9][A-Z0-9 -]{1,19}");

	private final VehicleRepository vehicles;
	private final SchoolDirectory schools;
	private final AuditTrail audit;
	private final Clock clock;
	private final BusinessZone zone;

	FleetService(VehicleRepository vehicles, SchoolDirectory schools, AuditTrail audit, Clock clock, BusinessZone zone) {
		this.vehicles = vehicles;
		this.schools = schools;
		this.audit = audit;
		this.clock = clock;
		this.zone = zone;
	}

	@Override
	public List<VehicleView> ofSchool(UUID schoolId) {
		return vehicles.findBySchoolIdOrderByCreatedAtAscIdAsc(schoolId).stream().map(Vehicle::toView).toList();
	}

	@Override
	public Optional<VehicleView> byId(UUID vehicleId) {
		return vehicles.findById(vehicleId).map(Vehicle::toView);
	}

	@Override
	@Transactional
	public void lock(UUID vehicleId) {
		vehicles.lockById(vehicleId).orElseThrow(() -> new NotFoundException("vehicle", vehicleId));
	}

	@Override
	@Transactional
	public void retire(UUID schoolId, UUID vehicleId) {
		Vehicle v = owned(schoolId, vehicleId);
		if ("retired".equals(v.status())) {
			return;
		}
		v.setStatus("retired");
		audit.record("vehicle.retire", "vehicle", vehicleId, schoolId, Map.of());
	}

	/** Vehicles page: "Maintenance" / "Back in service". Lessons can't be booked in a vehicle under maintenance. */
	@Transactional
	VehicleView setStatus(CurrentUser user, UUID schoolId, UUID vehicleId, String status) {
		user.requireSchool(schoolId, Role.OFFICE);
		if (!Set.of("active", "maintenance").contains(status)) {
			throw new InvalidParameterException("status", "status must be active or maintenance.");
		}
		Vehicle v = owned(schoolId, vehicleId);
		v.setStatus(status);
		audit.record("vehicle.status", "vehicle", vehicleId, schoolId, Map.of("status", status));
		return v.toView();
	}

	/**
	 * Vehicles page "Add vehicle". The office (owner, front desk, accountant) keeps the fleet, as it
	 * already does with maintenance. A new vehicle starts active.
	 */
	@Transactional
	VehicleView create(CurrentUser user, UUID schoolId, Vehicle.Details input) {
		user.requireSchool(schoolId, Role.OFFICE);
		Vehicle.Details d = checked(schoolId, input);
		if (vehicles.existsBySchoolIdAndReg(schoolId, d.reg())) {
			throw duplicate(d.reg());
		}
		Vehicle v = vehicles.saveAndFlush(new Vehicle(schoolId, d, clock.instant()));
		audit.record("vehicle.create", "vehicle", v.getId(), schoolId, Map.of("reg", d.reg()));
		return v.toView();
	}

	/** Vehicles page "Edit": details, and new expiry dates after a licence or insurance renewal. */
	@Transactional
	VehicleView update(CurrentUser user, UUID schoolId, UUID vehicleId, Vehicle.Details input) {
		user.requireSchool(schoolId, Role.OFFICE);
		Vehicle v = owned(schoolId, vehicleId);
		Vehicle.Details d = checked(schoolId, input);
		if (vehicles.existsBySchoolIdAndRegAndIdNot(schoolId, d.reg(), vehicleId)) {
			throw duplicate(d.reg());
		}
		v.update(d, clock.instant());
		audit.record("vehicle.update", "vehicle", vehicleId, schoolId, Map.of("reg", d.reg()));
		return v.toView();
	}

	/* ------------------------------------------------------------------ */

	/** Another school's vehicle is "not found" (tenancy convention: 404, not 403). */
	private Vehicle owned(UUID schoolId, UUID vehicleId) {
		return vehicles.findById(vehicleId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("vehicle", vehicleId));
	}

	private Vehicle.Details checked(UUID schoolId, Vehicle.Details d) {
		if (d.branchId() == null
				|| schools.branchesOf(List.of(schoolId)).stream().map(BranchView::id).noneMatch(d.branchId()::equals)) {
			throw new InvalidParameterException("branchId", "Choose one of your branches.");
		}
		String reg = d.reg() == null ? "" : d.reg().strip().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
		if (!REG.matcher(reg).matches()) {
			throw new InvalidParameterException("reg", "Enter the registration number, for example WP CAB-4521.");
		}
		String model = d.model() == null ? "" : d.model().strip().replaceAll("\\s+", " ");
		if (model.isEmpty() || model.length() > 80) {
			throw new InvalidParameterException("model", "Enter the make and model (up to 80 characters).");
		}
		VehicleClass cls = d.cls();
		if (cls == null) {
			throw new InvalidParameterException("cls", "Choose the vehicle class.");
		}
		if (!Set.of("manual", "auto").contains(String.valueOf(d.transmission()))) {
			throw new InvalidParameterException("transmission", "Choose manual or automatic.");
		}
		date("revenueExpiry", d.revenueExpiry(), "revenue licence");
		date("insuranceExpiry", d.insuranceExpiry(), "insurance");
		date("emissionExpiry", d.emissionExpiry(), "emission test");
		return new Vehicle.Details(d.branchId(), reg, model, cls, d.transmission(), d.revenueExpiry(), d.insuranceExpiry(), d.emissionExpiry());
	}

	/** Past dates are allowed (the vehicle just can't be booked until renewed); typos far in the future are not. */
	private void date(String field, LocalDate date, String label) {
		if (date == null) {
			throw new InvalidParameterException(field, "Enter the " + label + " expiry date.");
		}
		LocalDate today = zone.dateOf(clock.instant());
		if (date.isBefore(today.minusYears(5)) || date.isAfter(today.plusYears(10))) {
			throw new InvalidParameterException(field, "Check the " + label + " expiry date.");
		}
	}

	private static ConflictException duplicate(String reg) {
		return new ConflictException("duplicate-vehicle", "You already have a vehicle registered as " + reg + ".");
	}
}
