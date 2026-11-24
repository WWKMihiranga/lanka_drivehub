package lk.drivehub.learners.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import lk.drivehub.identity.Memberships;
import lk.drivehub.identity.PhoneVerified;
import lk.drivehub.learners.Learners;
import lk.drivehub.learners.NewStudent;
import lk.drivehub.learners.StudentRecord;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class JpaLearners implements Learners {

	private final StudentRepository students;
	private final GuardianRepository guardians;
	private final NicProtector nic;
	private final Memberships memberships;
	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final ConsentStore consents;
	private final DataRequests requests;

	JpaLearners(StudentRepository students, GuardianRepository guardians, NicProtector nic, Memberships memberships, JdbcTemplate jdbc,
			Clock clock, ConsentStore consents, DataRequests requests) {
		this.consents = consents;
		this.requests = requests;
		this.students = students;
		this.guardians = guardians;
		this.nic = nic;
		this.memberships = memberships;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	@Transactional
	public UUID findOrCreate(NewStudent d) {
		String nicHash = d.nic() == null || d.nic().isBlank() ? null : nic.hash(d.nic());
		Student student = students.findByPhone(d.phone()).orElse(null);
		if (nicHash != null) {
			var byNic = students.findByNicHash(nicHash);
			if (byNic.isPresent() && (student == null || !byNic.get().getId().equals(student.getId()))) {
				throw new ConflictException("nic-in-use", "That NIC is already registered with another mobile number.");
			}
		}
		if (student == null) {
			student = students.save(new Student(d.name().strip(), d.dob(), d.phone(), d.email(), d.language(), d.gender(), d.town()));
			if (d.guardian() != null) {
				guardians.save(new Guardian(student.getId(), d.guardian().name(), d.guardian().phone(), d.guardian().relation(),
						clock.instant()));
				UUID id = student.getId();
				lk.drivehub.shared.domain.PhoneNumbers.normalizeMobile(d.guardian().phone())
					.ifPresent(m -> memberships.grantGuardian(m, d.guardian().name(), id));
			}
		}
		if (nicHash != null && !student.hasNic()) {
			student.setNic(nic.encrypt(d.nic()), nicHash, NicProtector.mask(d.nic()));
		}
		if (d.userId() != null) {
			link(student, d.userId());
		}
		return student.getId();
	}

	private static final java.util.regex.Pattern NIC_FORMAT = java.util.regex.Pattern.compile("^(\\d{9}[vVxX]|\\d{12})$");

	@Override
	@Transactional
	public StudentRecord update(UUID studentId, lk.drivehub.learners.StudentChanges c) {
		Student s = students.findById(studentId).filter(x -> !x.anonymised()).orElseThrow(() -> new NotFoundException("student", studentId));
		String name = null;
		if (c.name() != null) {
			name = c.name().strip().replaceAll("\\s+", " ");
			if (name.isEmpty() || name.length() > 120) {
				throw new lk.drivehub.shared.error.InvalidParameterException("name", "Enter the full name as on the NIC.");
			}
		}
		if (c.dob() != null && (c.dob().isAfter(java.time.LocalDate.now(clock).minusYears(15)) || c.dob().isBefore(java.time.LocalDate.now(clock).minusYears(100)))) {
			throw new lk.drivehub.shared.error.InvalidParameterException("dob", "Check the date of birth.");
		}
		String phone = null;
		if (c.phone() != null) {
			phone = lk.drivehub.shared.domain.PhoneNumbers.normalizeMobile(c.phone())
				.orElseThrow(() -> new lk.drivehub.shared.error.InvalidParameterException("phone", "Enter a mobile number, for example 077 123 4567."));
			if (!phone.equals(s.phone())) {
				if (s.userId() != null) {
					throw new ConflictException("phone-linked", "This student signs in with their number. They change it from their own app.");
				}
				if (students.findByPhone(phone).isPresent()) {
					throw new ConflictException("phone-in-use", "Another student already uses that number.");
				}
			}
		}
		if (c.language() != null && !java.util.Set.of("si", "ta", "en").contains(c.language())) {
			throw new lk.drivehub.shared.error.InvalidParameterException("language", "Choose Sinhala, Tamil or English.");
		}
		if (c.gender() != null && !java.util.Set.of("", "female", "male").contains(c.gender())) {
			throw new lk.drivehub.shared.error.InvalidParameterException("gender", "Choose female, male or not given.");
		}
		String town = c.town() == null ? null : c.town().strip();
		if (town != null && town.length() > 80) {
			throw new lk.drivehub.shared.error.InvalidParameterException("town", "Keep the town under 80 characters.");
		}
		if (c.nic() != null && !c.nic().isBlank()) {
			String raw = c.nic().strip();
			if (!NIC_FORMAT.matcher(raw).matches()) {
				throw new lk.drivehub.shared.error.InvalidParameterException("nic", "Enter the NIC: 12 digits, or 9 digits and V.");
			}
			String hash = nic.hash(raw);
			var other = students.findByNicHash(hash);
			if (other.isPresent() && !other.get().getId().equals(studentId)) {
				throw new ConflictException("nic-in-use", "That NIC is already registered with another mobile number.");
			}
			s.setNic(nic.encrypt(raw), hash, NicProtector.mask(raw));
		}
		s.update(name, c.dob(), phone, c.language(), c.gender(), town);
		if (c.language() != null && s.userId() != null) {
			memberships.setLocale(s.userId(), c.language());
		}
		if (c.removeGuardian() || c.guardian() != null) {
			Guardian current = guardians.findById(studentId).orElse(null);
			if (current != null) {
				lk.drivehub.shared.domain.PhoneNumbers.normalizeMobile(current.phone()).ifPresent(m -> memberships.revokeGuardian(m, studentId));
			}
			if (c.guardian() == null) {
				if (current != null) {
					guardians.delete(current);
				}
			}
			else {
				var g = c.guardian();
				String gName = g.name() == null ? "" : g.name().strip();
				String gPhone = lk.drivehub.shared.domain.PhoneNumbers.normalizeMobile(g.phone() == null ? "" : g.phone())
					.orElseThrow(() -> new lk.drivehub.shared.error.InvalidParameterException("guardianPhone", "Enter the guardian's mobile number."));
				if (gName.isEmpty() || gName.length() > 120) {
					throw new lk.drivehub.shared.error.InvalidParameterException("guardianName", "Enter the guardian's name.");
				}
				String relation = g.relation() == null || g.relation().isBlank() ? "Guardian" : g.relation().strip();
				if (relation.length() > 30) {
					throw new lk.drivehub.shared.error.InvalidParameterException("guardianRelation", "Keep the relation short, for example Father.");
				}
				if (current == null) {
					guardians.save(new Guardian(studentId, gName, gPhone, relation, clock.instant()));
				}
				else {
					current.update(gName, gPhone, relation, clock.instant());
				}
				memberships.grantGuardian(gPhone, gName, studentId);
			}
		}
		return s.toRecord(guardians.findById(studentId).orElse(null));
	}

	/** A walk-in student (or anyone enrolled by phone) claims their profile by signing in with that phone. */
	@EventListener
	@Transactional
	void onPhoneVerified(PhoneVerified e) {
		students.findByPhone(e.phone()).ifPresent(s -> link(s, e.userId()));
	}

	private void link(Student s, UUID userId) {
		if (s.userId() != null && !s.userId().equals(userId)) {
			return; // already claimed by another account; keep the first owner
		}
		s.linkUser(userId);
		memberships.grantStudent(userId, s.getId());
		memberships.nameIfUnnamed(userId, s.name());
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<StudentRecord> byId(UUID id) {
		return students.findById(id).map(s -> s.toRecord(guardians.findById(id).orElse(null)));
	}

	@Override
	@Transactional(readOnly = true)
	public List<StudentRecord> byIds(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<UUID, Guardian> gs = guardians.findAllById(ids).stream().collect(Collectors.toMap(Guardian::studentId, Function.identity()));
		return students.findAllById(ids).stream().map(s -> s.toRecord(gs.get(s.getId()))).toList();
	}

	@Override
	@Transactional
	public void lock(UUID studentId) {
		students.lockById(studentId).orElseThrow(() -> new NotFoundException("student", studentId));
	}

	@Override
	@Transactional(readOnly = true)
	public List<StudentRecord> forSchool(Collection<UUID> ids, UUID schoolId) {
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<UUID, Boolean> sharing = consents.latestForSchool(ids, schoolId);
		return byIds(ids).stream().map(r -> sharing.getOrDefault(r.id(), true) ? r : r.withheld()).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public boolean sharesWith(UUID studentId, UUID schoolId) {
		return consents.latestForSchool(List.of(studentId), schoolId).getOrDefault(studentId, true);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, Boolean> sharingOf(UUID studentId) {
		return consents.latestOfStudent(studentId);
	}

	@Override
	@Transactional(readOnly = true)
	public lk.drivehub.learners.PersonalData personalData(UUID studentId) {
		Student s = students.findById(studentId).orElseThrow(() -> new NotFoundException("student", studentId));
		StudentRecord r = s.toRecord(guardians.findById(studentId).orElse(null));
		String fullNic = s.nicEncrypted() == null ? null : nic.decrypt(s.nicEncrypted());
		return new lk.drivehub.learners.PersonalData(r.id(), r.name(), fullNic, r.dob(), r.phone(), r.email(), r.language(), r.gender(), r.town(),
				r.guardian(), consents.historyOf(studentId), requests.of(studentId));
	}

	@Override
	@Transactional
	public void recordExport(UUID studentId) {
		requests.recordExport(studentId);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<java.time.Instant> deletionDue(UUID studentId) {
		return requests.pendingDeletion(studentId);
	}

	@Override
	@Transactional
	public void grantConsent(UUID studentId, UUID schoolId) {
		students.flush(); // a student created in this transaction must reach the database before the JDBC insert
		var now = Timestamp.from(clock.instant());
		jdbc.update("INSERT INTO consent (id, student_id, school_id, granted_at) VALUES (?, ?, ?, ?)", UuidBytes.of(UUID.randomUUID()),
				UuidBytes.of(studentId), UuidBytes.of(schoolId), now);
	}
}
