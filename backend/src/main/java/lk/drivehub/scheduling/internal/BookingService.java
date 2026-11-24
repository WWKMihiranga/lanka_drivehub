package lk.drivehub.scheduling.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.catalogue.PackageView;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.fleet.Fleet;
import lk.drivehub.fleet.VehicleView;
import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.instructors.InstructorView;
import lk.drivehub.learners.Learners;
import lk.drivehub.learners.StudentRecord;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.scheduling.EventView;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.ForbiddenException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Grant;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Booking, cancelling, attendance and lesson results. Every booking locks the instructor, vehicle
 * and student rows (always in that order, so concurrent bookings can't deadlock), re-reads the
 * clashing events and only then inserts: two people can't take the same slot.
 */
@Service
@Transactional
class BookingService {

	/** Start times offered in the student app (same as src/app/student/book). */
	static final List<LocalTime> STUDENT_TIMES = List.of(LocalTime.of(6, 30), LocalTime.of(7, 30), LocalTime.of(8, 30),
			LocalTime.of(9, 30), LocalTime.of(10, 30), LocalTime.of(11, 30), LocalTime.of(13, 0), LocalTime.of(14, 0), LocalTime.of(15, 0),
			LocalTime.of(16, 0), LocalTime.of(17, 0), LocalTime.of(18, 0));

	record Slot(Instant start, Instant end, boolean ok, List<String> problems) {
	}

	private final CalendarEventRepository events;
	private final Enrolments enrolments;
	private final PackageDirectory packages;
	private final InstructorDirectory instructors;
	private final Fleet fleet;
	private final Learners learners;
	private final SchoolDirectory schools;
	private final Notifier sms;
	private final JdbcTemplate jdbc;
	private final BusinessZone zone;
	private final Clock clock;

	BookingService(CalendarEventRepository events, Enrolments enrolments, PackageDirectory packages, InstructorDirectory instructors,
			Fleet fleet, Learners learners, SchoolDirectory schools, Notifier sms, JdbcTemplate jdbc, BusinessZone zone, Clock clock) {
		this.events = events;
		this.enrolments = enrolments;
		this.packages = packages;
		this.instructors = instructors;
		this.fleet = fleet;
		this.learners = learners;
		this.schools = schools;
		this.sms = sms;
		this.jdbc = jdbc;
		this.zone = zone;
		this.clock = clock;
	}

	/* --------------------------------- booking --------------------------------- */

	/** Front desk books a lesson, choosing instructor and vehicle. */
	EventView bookForSchool(CurrentUser user, UUID schoolId, UUID enrolmentId, Instant start, UUID instructorId, UUID vehicleId) {
		user.requireSchool(schoolId, Role.OFFICE);
		EnrolmentView e = enrolmentOfSchool(enrolmentId, schoolId);
		return book(e, start, instructorId != null ? instructorId : e.instructorId(), vehicleId, null, user.userId());
	}

	/** Student books with their regular instructor and the school's matching car. */
	EventView bookForStudent(CurrentUser user, UUID enrolmentId, Instant start) {
		EnrolmentView e = ownEnrolment(user, enrolmentId);
		PackageView pkg = pkg(e);
		VehicleView car = defaultVehicle(e.schoolId(), pkg).orElseThrow(
				() -> new BusinessRuleException("no-vehicle", "The school has no vehicle for your course available right now."));
		String town = learners.byId(e.studentId()).map(StudentRecord::town).orElse("");
		return book(e, start, e.instructorId(), car.id(), town.isBlank() ? null : town + " junction", user.userId());
	}

	/** Which of the day's start times the student can book (server-side: it sees every school booking). */
	@Transactional(readOnly = true)
	List<Slot> studentSlots(CurrentUser user, UUID enrolmentId, LocalDate day) {
		EnrolmentView e = ownEnrolment(user, enrolmentId);
		PackageView pkg = pkg(e);
		InstructorView teacher = instructor(e.instructorId(), e.schoolId());
		Optional<VehicleView> car = defaultVehicle(e.schoolId(), pkg);
		int minutes = schools.settingsOf(e.schoolId()).lessonMinutes();
		List<Slot> out = new ArrayList<>();
		for (LocalTime t : STUDENT_TIMES) {
			ZonedDateTime s = day.atTime(t).atZone(zone.id());
			Instant start = s.toInstant();
			Instant end = s.plusMinutes(minutes).toInstant();
			if (car.isEmpty()) {
				out.add(new Slot(start, end, false, List.of("vehicle_class")));
				continue;
			}
			List<String> problems = problems(e, pkg, teacher, car.get(), start, end, null);
			out.add(new Slot(start, end, problems.isEmpty(), problems));
		}
		return out;
	}

	private EventView book(EnrolmentView e, Instant start, UUID instructorId, UUID vehicleId, String pickup, UUID bookedBy) {
		if (!"active".equals(e.status())) {
			throw new BusinessRuleException("enrolment-not-active", "Lessons can only be booked for an active enrolment.");
		}
		if (vehicleId == null) {
			throw new InvalidParameterException("vehicleId", "Choose a vehicle.");
		}
		PackageView pkg = pkg(e);
		InstructorView teacher = instructor(instructorId, e.schoolId());
		VehicleView car = fleet.byId(vehicleId).filter(v -> v.schoolId().equals(e.schoolId()))
			.orElseThrow(() -> new NotFoundException("vehicle", vehicleId));

		instructors.lock(teacher.id());
		fleet.lock(car.id());
		learners.lock(e.studentId());

		int minutes = schools.settingsOf(e.schoolId()).lessonMinutes();
		Instant end = start.plus(Duration.ofMinutes(minutes));
		List<String> problems = problems(e, pkg, teacher, car, start, end, null);
		if (!problems.isEmpty()) {
			throw new BusinessRuleException("slot-unavailable", "That lesson can't be booked.", Map.of("problems", problems));
		}
		CalendarEvent ev = events.save(CalendarEvent.lesson(e.schoolId(), title(pkg.cls()), start, end, e.studentId(), e.id(), teacher.id(),
				car.id(), e.branchId(), pickup, bookedBy));
		notifyStudent(e.studentId(), e.schoolId(), "lesson.booked", Map.of("when", start, "instructor", teacher.name()));
		return ev.toView();
	}

	private List<String> problems(EnrolmentView e, PackageView pkg, InstructorView teacher, VehicleView car, Instant start, Instant end,
			UUID ignore) {
		var settings = schools.settingsOf(e.schoolId());
		var startZ = start.atZone(zone.id());
		var busy = events.overlapping(start, end, teacher.id(), car.id(), e.studentId()).stream()
			.map(x -> new SlotRules.Busy(x.getId(), x.status(), x.start(), x.end(), x.instructorId(), x.vehicleId(), x.studentId()))
			.toList();
		return SlotRules.check(new SlotRules.Lesson(start, end, startZ.toLocalDate()),
				new SlotRules.Learner(e.studentId(), e.permitDate(), e.balance()), new SlotRules.Course(pkg.cls(), pkg.transmission()),
				new SlotRules.Teacher(teacher.id(), teacher.licenceExpiry()),
				new SlotRules.Car(car.id(), car.cls(), car.transmission(), car.status(), car.revenueExpiry(), car.insuranceExpiry()), busy,
				clock.instant(), settings.bookingBalanceLimit(), ignore,
				instructors.unavailableReason(teacher.id(), startZ, end.atZone(zone.id())));
	}

	/* ------------------------------- appointments ------------------------------- */

	static final Map<String, String> APPOINTMENT_TITLES = Map.of("theory", "Theory class", "written", "DMT written test", "trial",
			"DMT practical trial", "medical", "NTMI medical");

	record Appointment(String type, UUID enrolmentId, Instant start, Integer minutes, UUID instructorId, UUID vehicleId, UUID branchId,
			String title, String note, Integer capacity, List<UUID> enrolmentIds) {
	}

	/**
	 * Calendar "New appointment": a theory class for several students, or one student's DMT written
	 * test, DMT trial or NTMI medical. Office staff. The instructor, vehicle and student(s) must be
	 * free; the student gets an SMS now and the reminder job's SMS a day before.
	 */
	EventView createAppointment(CurrentUser user, UUID schoolId, Appointment a) {
		user.requireSchool(schoolId, Role.OFFICE);
		String type = a.type() == null ? "" : a.type();
		if (!APPOINTMENT_TITLES.containsKey(type)) {
			throw new InvalidParameterException("type", "Choose a theory class, written test, trial or medical.");
		}
		Instant now = clock.instant();
		if (a.start() == null || !a.start().isAfter(now)) {
			throw new InvalidParameterException("start", "Choose a date and time in the future.");
		}
		int minutes = a.minutes() == null ? ("theory".equals(type) ? 120 : 60) : a.minutes();
		if (minutes < 15 || minutes > 480) {
			throw new InvalidParameterException("minutes", "Choose 15 minutes to 8 hours.");
		}
		Instant end = a.start().plus(Duration.ofMinutes(minutes));
		String title = a.title() == null || a.title().isBlank() ? APPOINTMENT_TITLES.get(type) : a.title().strip();
		String note = a.note() == null || a.note().isBlank() ? null : a.note().strip();
		if (title.length() > 160 || (note != null && note.length() > 200)) {
			throw new InvalidParameterException(title.length() > 160 ? "title" : "note", "That's too long.");
		}
		InstructorView teacher = a.instructorId() == null ? null
				: instructors.byId(a.instructorId()).filter(i -> i.schoolId().equals(schoolId) && i.active())
					.orElseThrow(() -> new InvalidParameterException("instructorId", "Choose one of your instructors."));
		VehicleView car = a.vehicleId() == null ? null
				: fleet.byId(a.vehicleId()).filter(v -> v.schoolId().equals(schoolId) && "active".equals(v.status()))
					.orElseThrow(() -> new InvalidParameterException("vehicleId", "Choose one of your vehicles in service."));

		CalendarEvent ev;
		if ("theory".equals(type)) {
			UUID branch = a.branchId();
			if (branch == null || schools.branchesOf(List.of(schoolId)).stream().noneMatch(b -> b.id().equals(branch))) {
				throw new InvalidParameterException("branchId", "Choose the branch where the class is held.");
			}
			List<EnrolmentView> who = (a.enrolmentIds() == null ? List.<UUID>of() : a.enrolmentIds()).stream().distinct()
				.map(id -> enrolmentOfSchool(id, schoolId)).toList();
			int capacity = a.capacity() == null ? Math.max(who.size(), 20) : a.capacity();
			if (capacity < 1 || capacity > 100 || capacity < who.size()) {
				throw new InvalidParameterException("capacity", "Seats must be 1 to 100, and at least the number of students added.");
			}
			if (teacher != null) {
				instructors.lock(teacher.id());
				clash(a.start(), end, teacher.id(), null, null, null);
			}
			ev = events.save(CalendarEvent.appointment(schoolId, type, title, a.start(), end, null, null, teacher == null ? null : teacher.id(), null,
					branch, capacity, who.stream().map(EnrolmentView::studentId).toList(), note, user.userId()));
			for (EnrolmentView e : who) {
				notifyStudent(e.studentId(), schoolId, "theory.booked", Map.of("when", a.start(), "note", note == null ? "" : note,
						"school", schoolName(schoolId)));
			}
		}
		else {
			if (a.enrolmentId() == null) {
				throw new InvalidParameterException("enrolmentId", "Choose the student.");
			}
			EnrolmentView e = enrolmentOfSchool(a.enrolmentId(), schoolId);
			if (!"active".equals(e.status())) {
				throw new BusinessRuleException("enrolment-not-active", "Appointments can only be booked for an active enrolment.");
			}
			if (teacher != null) {
				instructors.lock(teacher.id());
			}
			if (car != null) {
				fleet.lock(car.id());
			}
			learners.lock(e.studentId());
			clash(a.start(), end, teacher == null ? null : teacher.id(), car == null ? null : car.id(), e.studentId(), null);
			ev = events.save(CalendarEvent.appointment(schoolId, type, title, a.start(), end, e.studentId(), e.id(),
					teacher == null ? null : teacher.id(), car == null ? null : car.id(), e.branchId(), null, List.of(), note, user.userId()));
			if ("trial".equals(type)) {
				enrolments.trialBooked(e.id(), a.start().atZone(zone.id()).toLocalDate());
			}
			notifyStudent(e.studentId(), schoolId, "exam.booked", Map.of("when", a.start(), "exam", new Sms.Phrase("exam." + type),
					"note", note == null ? "" : note, "school", schoolName(schoolId)));
		}
		return ev.toView();
	}

	/** Anyone in {@code [start, end)} who is already busy: 422 slot-unavailable with the frontend's codes. */
	private void clash(Instant start, Instant end, UUID instructorId, UUID vehicleId, UUID studentId, UUID ignore) {
		List<String> problems = new ArrayList<>();
		for (CalendarEvent x : events.overlapping(start, end, instructorId, vehicleId, studentId)) {
			if (x.getId().equals(ignore) || "cancelled".equals(x.status())) {
				continue;
			}
			if (instructorId != null && instructorId.equals(x.instructorId()) && !problems.contains("instructor_busy")) {
				problems.add("instructor_busy");
			}
			if (vehicleId != null && vehicleId.equals(x.vehicleId()) && !problems.contains("vehicle_busy")) {
				problems.add("vehicle_busy");
			}
			if (studentId != null && studentId.equals(x.studentId()) && !problems.contains("student_busy")) {
				problems.add("student_busy");
			}
		}
		if (!problems.isEmpty()) {
			throw new BusinessRuleException("slot-unavailable", "That time isn't free.", Map.of("problems", problems));
		}
	}

	private String schoolName(UUID schoolId) {
		return schools.byId(schoolId).map(s -> s.name()).orElse("");
	}

	/**
	 * Move a lesson or appointment to a new start (same length). Office staff any time; a student
	 * moves their own lesson only outside the free-cancellation cut-off. Lessons are checked like a
	 * new booking (the lesson itself doesn't count as a clash).
	 */
	EventView reschedule(CurrentUser user, UUID eventId, Instant start) {
		CalendarEvent ev = event(eventId);
		Access who = access(user, ev);
		Instant now = clock.instant();
		if (!"scheduled".equals(ev.status()) || ev.start().isBefore(now)) {
			throw new BusinessRuleException("not-movable", "Only upcoming lessons and appointments can be moved.");
		}
		if (start == null || !start.isAfter(now)) {
			throw new InvalidParameterException("start", "Choose a date and time in the future.");
		}
		if (who == Access.INSTRUCTOR || (who == Access.STUDENT && !"lesson".equals(ev.type()))) {
			throw new ForbiddenException("Ask the school office to move this.");
		}
		if (who == Access.STUDENT) {
			int cutoff = schools.settingsOf(ev.schoolId()).cancelCutoffHours();
			if (Duration.between(now, ev.start()).toMinutes() <= cutoff * 60L) {
				throw new BusinessRuleException("inside-cutoff", "Less than " + cutoff + " hours to go: call the school to change this lesson.",
						Map.of("cutoffHours", cutoff));
			}
		}
		Instant end = start.plus(Duration.between(ev.start(), ev.end()));
		if ("lesson".equals(ev.type())) {
			EnrolmentView e = enrolments.byId(ev.enrolmentId()).orElseThrow(() -> new NotFoundException("enrolment", ev.enrolmentId()));
			InstructorView teacher = instructor(ev.instructorId(), ev.schoolId());
			VehicleView car = fleet.byId(ev.vehicleId()).orElseThrow(() -> new NotFoundException("vehicle", ev.vehicleId()));
			instructors.lock(teacher.id());
			fleet.lock(car.id());
			learners.lock(e.studentId());
			List<String> problems = problems(e, pkg(e), teacher, car, start, end, ev.getId());
			if (!problems.isEmpty()) {
				throw new BusinessRuleException("slot-unavailable", "The lesson can't be moved there.", Map.of("problems", problems));
			}
			ev.move(start, end);
			notifyStudent(ev.studentId(), ev.schoolId(), "lesson.moved", Map.of("when", start, "instructor", teacher.name()));
		}
		else {
			clash(start, end, ev.instructorId(), ev.vehicleId(), ev.studentId(), ev.getId());
			ev.move(start, end);
			if ("trial".equals(ev.type()) && ev.enrolmentId() != null) {
				enrolments.trialBooked(ev.enrolmentId(), start.atZone(zone.id()).toLocalDate());
			}
			if (ev.studentId() != null) {
				notifyStudent(ev.studentId(), ev.schoolId(), "exam.booked", Map.of("when", start, "exam", new Sms.Phrase("exam." + ev.type()),
						"note", "", "school", schoolName(ev.schoolId())));
			}
		}
		return ev.toView();
	}

	/** The office records a written test or trial result on its calendar entry; the licence stage follows. */
	EventView result(CurrentUser user, UUID eventId, boolean passed) {
		CalendarEvent ev = event(eventId);
		if (access(user, ev) != Access.OFFICE) {
			throw new ForbiddenException("The school office records results.");
		}
		if (!Set.of("written", "trial").contains(ev.type()) || ev.enrolmentId() == null) {
			throw new BusinessRuleException("not-an-exam", "Results are recorded on written tests and trials.");
		}
		if (!"scheduled".equals(ev.status())) {
			throw new BusinessRuleException("not-markable", "This " + (ev.type().equals("trial") ? "trial" : "test") + " was already " + ev.status() + ".");
		}
		enrolments.recordResult(ev.enrolmentId(), ev.type(), passed, ev.start().atZone(zone.id()).toLocalDate(), user.userId());
		ev.setStatus("completed");
		return ev.toView();
	}

	/* ------------------------------- cancel / attend ------------------------------- */

	EventView cancel(CurrentUser user, UUID eventId) {
		CalendarEvent ev = event(eventId);
		Access who = access(user, ev); // tenant check first: another school's event is simply not found
		Instant now = clock.instant();
		// Students cancel their lessons; the office cancels anything (theory classes, exams, medicals too).
		if (!"scheduled".equals(ev.status()) || (who != Access.OFFICE && !"lesson".equals(ev.type()))) {
			throw new BusinessRuleException("not-cancellable", "Only upcoming lessons can be cancelled.");
		}
		if (ev.end().isBefore(now)) {
			throw new BusinessRuleException("lesson-in-past", "This lesson has already happened.");
		}
		if (who == Access.STUDENT) {
			int cutoff = schools.settingsOf(ev.schoolId()).cancelCutoffHours();
			if (Duration.between(now, ev.start()).toMinutes() <= cutoff * 60L) {
				throw new BusinessRuleException("inside-cutoff", "Less than " + cutoff + " hours to go: call the school to change this lesson.",
						Map.of("cutoffHours", cutoff));
			}
		}
		ev.cancel(now);
		if (who != Access.STUDENT && "lesson".equals(ev.type())) {
			notifyStudent(ev.studentId(), ev.schoolId(), "lesson.cancelled", Map.of("when", ev.start()));
		}
		return ev.toView();
	}

	/** Office staff or the lesson's instructor mark it completed or no-show. */
	EventView attendance(CurrentUser user, UUID eventId, String status) {
		if (!"completed".equals(status) && !"no_show".equals(status)) {
			throw new InvalidParameterException("status", "status must be completed or no_show.");
		}
		CalendarEvent ev = event(eventId);
		if (access(user, ev) == Access.STUDENT) {
			throw new ForbiddenException("Students can't mark attendance.");
		}
		if (!"lesson".equals(ev.type()) || !"scheduled".equals(ev.status())) {
			throw new BusinessRuleException("not-markable", "Attendance can only be recorded once, on a scheduled lesson.");
		}
		ev.setStatus(status);
		return ev.toView();
	}

	/** Instructor finishes a lesson: present, today's skill ratings and a note for the student. */
	EventView complete(CurrentUser user, UUID eventId, Map<String, Integer> skills, String note) {
		CalendarEvent ev = event(eventId);
		Grant g = user.requireInstructor();
		if (!g.instructorId().equals(ev.instructorId())) {
			throw new NotFoundException("lesson", eventId);
		}
		if (!"lesson".equals(ev.type())) {
			throw new BusinessRuleException("not-a-lesson", "Only lessons have results.");
		}
		if ("completed".equals(ev.status())) {
			return ev.toView(); // repeated sync from the car: already saved
		}
		if (!"scheduled".equals(ev.status())) {
			throw new BusinessRuleException("not-markable", "This lesson was " + ev.status() + ".");
		}
		enrolments.rateSkills(ev.enrolmentId(), skills);
		for (var s : skills.entrySet()) {
			jdbc.update("INSERT INTO lesson_skill_rating (event_id, skill_key, score) VALUES (?, ?, ?)", UuidBytes.of(eventId), s.getKey(),
					s.getValue());
		}
		if (note != null && !note.isBlank()) {
			jdbc.update("INSERT INTO lesson_note (event_id, note, created_at) VALUES (?, ?, ?)", UuidBytes.of(eventId), note.strip(),
					Timestamp.from(clock.instant()));
		}
		ev.setStatus("completed");
		return ev.toView();
	}

	/* ------------------------------------------------------------------ */

	private enum Access {
		STUDENT, OFFICE, INSTRUCTOR
	}

	private Access access(CurrentUser user, CalendarEvent ev) {
		boolean office = user.grants().stream().anyMatch(g -> ev.schoolId().equals(g.schoolId()) && Role.OFFICE.contains(g.role()));
		if (office) {
			return Access.OFFICE;
		}
		boolean teaching = user.grants().stream().anyMatch(g -> g.role() == Role.INSTRUCTOR && g.instructorId() != null
				&& g.instructorId().equals(ev.instructorId()));
		if (teaching) {
			return Access.INSTRUCTOR;
		}
		if (user.studentId().map(id -> id.equals(ev.studentId())).orElse(false)) {
			return Access.STUDENT;
		}
		throw new NotFoundException("event", ev.getId());
	}

	private CalendarEvent event(UUID id) {
		return events.findById(id).orElseThrow(() -> new NotFoundException("event", id));
	}

	private EnrolmentView ownEnrolment(CurrentUser user, UUID enrolmentId) {
		UUID studentId = user.requireStudent();
		return enrolments.byId(enrolmentId).filter(e -> e.studentId().equals(studentId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
	}

	private EnrolmentView enrolmentOfSchool(UUID enrolmentId, UUID schoolId) {
		return enrolments.byId(enrolmentId).filter(e -> e.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
	}

	private PackageView pkg(EnrolmentView e) {
		return packages.byId(e.packageId()).orElseThrow(() -> new NotFoundException("package", e.packageId()));
	}

	private InstructorView instructor(UUID id, UUID schoolId) {
		return instructors.byId(id).filter(i -> i.schoolId().equals(schoolId)).orElseThrow(() -> new NotFoundException("instructor", id));
	}

	/** Same choice as the student app: an active vehicle of the class, the package's transmission first. */
	private Optional<VehicleView> defaultVehicle(UUID schoolId, PackageView pkg) {
		var ofClass = fleet.ofSchool(schoolId).stream().filter(v -> v.cls() == pkg.cls() && "active".equals(v.status())).toList();
		return ofClass.stream().filter(v -> v.transmission().equals(pkg.transmission())).findFirst().or(() -> ofClass.stream().findFirst());
	}

	private void notifyStudent(UUID studentId, UUID schoolId, String template, Map<String, Object> params) {
		if (studentId == null) {
			return;
		}
		learners.byId(studentId).ifPresent(s -> PhoneNumbers.normalizeMobile(s.phone()).ifPresent(phone -> {
			Sms m = Sms.to(phone, template).locale(s.language()).school(schoolId).user(s.userId());
			for (var p : params.entrySet()) {
				m = m.param(p.getKey(), p.getValue());
			}
			sms.sms(m);
		}));
	}

	static String title(VehicleClass cls) {
		return switch (cls) {
			case A -> "Motorcycle lesson";
			case B1 -> "Three-wheeler lesson";
			case C -> "Heavy vehicle lesson";
			case B -> "Car lesson";
		};
	}
}
