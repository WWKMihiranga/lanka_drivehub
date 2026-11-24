package lk.drivehub.devdata;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import lk.drivehub.devdata.DemoCatalogue.BranchRow;
import lk.drivehub.devdata.DemoCatalogue.InstructorRow;
import lk.drivehub.devdata.DemoCatalogue.PackageRow;
import lk.drivehub.devdata.DemoCatalogue.VehicleRow;

/**
 * Java port of {@code buildSeed()} in the frontend's src/lib/seed.ts (students, enrolments,
 * events, payments). Deterministic for a given day: same PRNG (mulberry32, seed 20261116), the
 * same order of random draws and the same JavaScript date arithmetic, so the API demo matches the
 * browser demo record for record. {@code DemoGeneratorParityTests} compares it with the JS output.
 * Keep the two in step: change seed.ts, re-export the fixture, update this.
 */
final class DemoGenerator {

	static final List<String> SKILL_KEYS = List.of("mirrors", "movingOff", "steering", "reverseParking", "lManoeuvre", "roadRules", "speed",
			"junctions");

	record Guardian(String name, String phone, String relation) {
	}

	record Student(String id, String name, String gender, String language, String town, String nic, LocalDate dob, String phone,
			String email, Guardian guardian) {
	}

	static final class Enrolment {

		String id, studentId, schoolId, packageId, instructorId, branchId, status, stage;
		Instant createdAt;
		LocalDate medicalDate, writtenDate, permitDate, trialDate, licensedDate;
		String writtenResult;
		int writtenAttempts, trialAttempts, lessonsTotal;
		int total, paid;
		Map<String, Integer> skills = new LinkedHashMap<>();
	}

	record Event(String id, String schoolId, String type, String title, Instant start, Instant end, String status, String studentId,
			String enrolmentId, String instructorId, String vehicleId, String branchId, String pickup, Integer capacity,
			List<String> attendees, List<String> focus, String note) {
	}

	record Payment(String id, String enrolmentId, String schoolId, String studentId, int amount, String method, Instant date,
			String status, String ref, String label) {
	}

	record Result(List<Student> students, List<Enrolment> enrolments, List<Event> events, List<Payment> payments) {
	}

	/** mulberry32, bit for bit as in seed.ts. */
	static final class Prng {

		private int a;

		Prng(int seed) {
			this.a = seed;
		}

		double next() {
			a += 0x6D2B79F5;
			int t = a;
			t = (t ^ (t >>> 15)) * (t | 1);
			t ^= t + (t ^ (t >>> 7)) * (t | 61);
			return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
		}

		<T> T pick(List<T> xs) {
			return xs.get((int) Math.floor(next() * xs.size()));
		}

		int floor(double times) {
			return (int) Math.floor(next() * times);
		}
	}

	private final DemoCatalogue c;
	private final ZoneId zone;

	DemoGenerator(DemoCatalogue catalogue, ZoneId zone) {
		this.c = catalogue;
		this.zone = zone;
	}

	Result generate(LocalDate t0) {
		Prng r = new Prng(20261116);

		/* ------------------------------ students ------------------------------ */
		List<Student> students = new ArrayList<>();
		for (int i = 0; i < c.names().size(); i++) {
			var n = c.names().get(i);
			boolean young = i == 8 || i == 19;
			int age = young ? 17 : 18 + r.floor(22);
			LocalDate dob = jsAddMonths(t0, -12 * age).minusDays(r.floor(300));
			String num = String.valueOf(200000000 + r.floor(99999999)).substring(0, 9);
			String nic = dob.getYear() + num.substring(0, 3) + "••••" + num.substring(num.length() - 1);
			String phone = "07" + r.pick(List.of("0", "1", "2", "5", "6", "7", "8")) + " " + (100 + r.floor(899)) + " " + (1000 + r.floor(8999));
			Guardian g = young ? new Guardian(i == 8 ? "Saman Herath" : "Kumari Jayasinghe", "077 412 9930", i == 8 ? "Father" : "Mother")
					: null;
			students.add(new Student("stu-%02d".formatted(i + 1), n.name(), n.gender(), n.language(), n.town(), nic, dob, phone,
					i == 0 ? "dilini.f@example.lk" : null, g));
		}

		/* ----------------------------- enrolments ----------------------------- */
		List<String> order = List.of("medical", "written", "permit", "training", "trial", "licensed");
		List<Enrolment> enrolments = new ArrayList<>();
		for (int i = 0; i < c.plan().size(); i++) {
			var p = c.plan().get(i);
			PackageRow pkg = find(c.packages(), x -> x.id().equals("pkg-" + p.school().substring(4) + "-" + p.pkg()));
			LocalDate created = t0.minusDays(p.weeksIn() * 7L + r.floor(5));
			List<InstructorRow> bySchool = c.instructors().stream().filter(x -> x.schoolId().equals(p.school())).toList();
			List<InstructorRow> insts = bySchool.stream().filter(x -> x.classes().contains(pkg.cls())).toList();
			InstructorRow instructor = i == 0 ? c.instructors().get(1) : r.pick(insts.isEmpty() ? bySchool : insts);
			BranchRow branch = find(c.branches(), b -> b.id().equals(instructor.branchId()));
			LocalDate medical = created.minusDays(3);
			int si = order.indexOf(p.stage());
			LocalDate written = si >= 2 ? created.plusDays(10 + r.floor(6)) : null;
			LocalDate permit = written;
			double level = p.stage().equals("training") ? 1.5 + (p.weeksIn() / 14.0) * 2.6
					: p.stage().equals("trial") || p.stage().equals("licensed") ? 4.5 : 0.5;
			Map<String, Integer> skills = makeSkills(r, si >= 3 ? level : 0);
			if (i == 0) {
				skills = skillMap(5, 4, 4, 3, 3, 4, 4, 3);
			}
			double paidShare = p.stage().equals("licensed") ? 1 : p.stage().equals("medical") ? 0.3
					: Math.min(1, 0.3 + p.weeksIn() / 20.0 + (r.next() < 0.25 ? -0.2 : 0));
			int price = pkg.price().intValueExact();
			long paid = Math.round((price * paidShare) / 500) * 500;

			Enrolment e = new Enrolment();
			e.id = "enr-%02d".formatted(i + 1);
			e.studentId = students.get(i).id();
			e.schoolId = p.school();
			e.packageId = pkg.id();
			e.instructorId = instructor.id();
			e.branchId = branch.id();
			e.status = p.stage().equals("licensed") ? "completed" : "active";
			e.stage = p.stage();
			e.createdAt = startOf(created);
			e.medicalDate = medical;
			e.writtenDate = written;
			e.writtenResult = written != null ? "pass" : null;
			e.writtenAttempts = written != null ? (r.next() < 0.2 ? 2 : 1) : 0;
			e.permitDate = permit;
			e.trialDate = p.stage().equals("licensed") ? t0.minusDays(14 + r.floor(20)) : null;
			e.trialAttempts = p.stage().equals("licensed") ? 1 : 0;
			e.licensedDate = p.stage().equals("licensed") ? t0.minusDays(10) : null;
			e.total = price;
			e.paid = (int) Math.min(price, Math.max(5000, paid));
			e.lessonsTotal = pkg.lessons();
			e.skills = skills;
			enrolments.add(e);
		}
		// Dilini also learns motorcycle at Green Lane (multi-school story).
		Enrolment d = new Enrolment();
		d.id = "enr-41";
		d.studentId = "stu-01";
		d.schoolId = "sch-02";
		d.packageId = "pkg-02-1";
		d.instructorId = "ins-05";
		d.branchId = "br-03";
		d.status = "active";
		d.stage = "training";
		d.createdAt = startOf(t0.minusDays(38));
		d.medicalDate = t0.minusDays(60);
		d.writtenDate = t0.minusDays(92);
		d.writtenResult = "pass";
		d.writtenAttempts = 1;
		d.permitDate = t0.minusDays(92);
		d.trialAttempts = 0;
		d.total = 17500;
		d.paid = 10000;
		d.lessonsTotal = 9;
		d.skills = skillMap(4, 3, 3, 2, 2, 4, 3, 3);
		enrolments.add(d);
		Enrolment dilini = enrolments.get(0);
		dilini.writtenDate = t0.minusDays(76);
		dilini.permitDate = t0.minusDays(76);
		dilini.medicalDate = t0.minusDays(98);
		dilini.createdAt = startOf(t0.minusDays(95));

		/* ------------------------------- events ------------------------------- */
		List<Event> events = new ArrayList<>();
		int[] evN = { 0 };
		double[] hours = { 6.5, 8, 9.5, 11, 14, 15.5, 17 };
		Placer place = (e, day, status) -> {
			PackageRow pkg = find(c.packages(), k -> k.id().equals(e.packageId));
			List<VehicleRow> vehs = c.vehicles().stream()
				.filter(v -> v.schoolId().equals(e.schoolId) && v.cls().equals(pkg.cls()) && v.status().equals("active")).toList();
			VehicleRow veh = vehs.stream().filter(v -> v.transmission().equals(pkg.transmission())).findFirst()
				.orElse(vehs.isEmpty() ? null : vehs.get(0));
			for (int attempt = 0; attempt < hours.length; attempt++) {
				double h = hours[(r.floor(hours.length) + attempt) % hours.length];
				Instant start = at(day, (int) Math.floor(h), (int) ((h % 1) * 60));
				Instant end = start.plusSeconds(3600);
				boolean clash = events.stream().anyMatch(ev -> start.isBefore(ev.end()) && ev.start().isBefore(end)
						&& (e.instructorId.equals(ev.instructorId()) || (veh != null && veh.id().equals(ev.vehicleId()))
								|| e.studentId.equals(ev.studentId())));
				if (clash) {
					continue;
				}
				BranchRow branch = find(c.branches(), b -> b.id().equals(e.branchId));
				Student st = find(students, s -> s.id().equals(e.studentId));
				String id = "evt-%04d".formatted(++evN[0]);
				String pickup = r.next() < 0.5 ? st.town() + " junction" : branch.name();
				String f1 = r.pick(SKILL_KEYS);
				String f2 = r.pick(SKILL_KEYS);
				List<String> focus = f1.equals(f2) ? List.of(f1) : List.of(f1, f2);
				events.add(new Event(id, e.schoolId, "lesson", lessonTitle(pkg.cls()), start, end, status, e.studentId, e.id, e.instructorId,
						veh == null ? null : veh.id(), branch.id(), pickup, null, null, focus, null));
				return;
			}
		};

		// Theory classes (Tue & Thu, 5 pm) for each listed school.
		for (var s : c.schools()) {
			if (!s.status().equals("active")) {
				continue;
			}
			for (int dd = -14; dd <= 14; dd++) {
				LocalDate day = t0.plusDays(dd);
				if (day.getDayOfWeek() != DayOfWeek.TUESDAY && day.getDayOfWeek() != DayOfWeek.THURSDAY) {
					continue;
				}
				BranchRow br = find(c.branches(), b -> b.schoolId().equals(s.id()));
				String instructorId = c.instructors().stream().filter(x -> x.schoolId().equals(s.id())).map(InstructorRow::id).findFirst()
					.orElse(null);
				List<String> attendees = enrolments.stream().filter(e -> e.schoolId.equals(s.id()) && !e.stage.equals("licensed"))
					.map(e -> e.studentId).toList();
				events.add(new Event("evt-%04d".formatted(++evN[0]), s.id(), "theory", "Theory class — road signs and rules", at(day, 17, 0),
						at(day, 18, 30), dd < 0 ? "completed" : "scheduled", null, null, instructorId, null, br.id(), null, 24, attendees, null,
						null));
			}
		}
		for (Enrolment e : enrolments) {
			if (!e.stage.equals("training") && !e.stage.equals("trial")) {
				continue;
			}
			int perWeek = e.schoolId.equals("sch-01") ? 2 : 1;
			for (int dd = -21; dd <= 21; dd++) {
				LocalDate day = t0.plusDays(dd);
				if (day.getDayOfWeek() == DayOfWeek.SUNDAY) {
					continue;
				}
				if (r.next() > perWeek / 6.0) {
					continue;
				}
				String status = dd < 0 ? (r.next() < 0.08 ? "no_show" : "completed") : "scheduled";
				place.at(e, day, status);
			}
		}
		// The demo student has visible lessons this week and next.
		for (int dd : new int[] { 0, 2, 5, 9 }) {
			LocalDate day = t0.plusDays(dd);
			if (day.getDayOfWeek() == DayOfWeek.SUNDAY) {
				continue;
			}
			boolean already = events.stream().anyMatch(ev -> "stu-01".equals(ev.studentId()) && ev.schoolId().equals("sch-01")
					&& localDay(ev.start()).equals(day));
			if (!already) {
				place.at(enrolments.get(0), day, "scheduled");
			}
		}
		for (int dd : new int[] { 1, 6 }) {
			place.at(enrolments.get(enrolments.size() - 1), t0.plusDays(dd), "scheduled");
		}
		// Instructor demo: Chandani has a full-looking today.
		enrolments.stream().filter(x -> x.instructorId.equals("ins-02") && x.stage.equals("training")).limit(4).toList().forEach(e -> {
			if (events.stream().noneMatch(ev -> e.id.equals(ev.enrolmentId()) && localDay(ev.start()).equals(t0))) {
				place.at(e, t0, "scheduled");
			}
		});

		events.add(new Event("evt-%04d".formatted(++evN[0]), "sch-03", "simulator", "Simulator — night driving", at(t0.plusDays(3), 18, 0),
				at(t0.plusDays(3), 19, 0), "scheduled", "stu-28", "enr-28", null, null, "br-04", null, null, null, null, null));

		for (Enrolment e : enrolments) {
			BranchRow branch = find(c.branches(), b -> b.id().equals(e.branchId));
			if (e.stage.equals("written")) {
				LocalDate day = weekday(t0.plusDays(2 + r.floor(9)));
				events.add(new Event("evt-%04d".formatted(++evN[0]), e.schoolId, "written", "DMT written exam", at(day, 9, 0), at(day, 10, 0),
						"scheduled", e.studentId, e.id, null, null, branch.id(), null, null, null, null,
						"DMT Werahera — bring NIC, medical and appointment slip"));
			}
			if (e.stage.equals("medical")) {
				LocalDate day = weekday(t0.plusDays(1 + r.floor(6)));
				events.add(new Event("evt-%04d".formatted(++evN[0]), e.schoolId, "medical", "NTMI medical", at(day, 8, 30), at(day, 9, 30),
						"scheduled", e.studentId, e.id, null, null, null, null, null, null, null,
						"NTMI, Werahera — bring NIC and spectacles if you wear them"));
			}
			if (e.stage.equals("trial")) {
				LocalDate day = weekday(t0.plusDays(3 + r.floor(12)));
				VehicleRow veh = c.vehicles().stream().filter(v -> v.schoolId().equals(e.schoolId) && v.status().equals("active")).findFirst()
					.orElse(null);
				events.add(new Event("evt-%04d".formatted(++evN[0]), e.schoolId, "trial", "DMT practical trial", at(day, 8, 0), at(day, 10, 0),
						"scheduled", e.studentId, e.id, e.instructorId, veh == null ? null : veh.id(), null, null, null, null, null,
						"Trial vehicle provided by the school. Arrive by 7.30 am."));
				e.trialDate = day;
			}
		}

		/* ------------------------------ payments ------------------------------ */
		List<String> methods = List.of("card", "lankaqr", "ezcash", "cash", "bank", "card", "cash");
		List<Payment> payments = new ArrayList<>();
		int pN = 0;
		for (Enrolment e : enrolments) {
			Instant created = e.createdAt;
			int deposit = (int) Math.min(e.paid, Math.round(e.total * 0.4 / 500) * 500);
			pN++;
			payments.add(new Payment("pay-" + pN, e.id, e.schoolId, e.studentId, deposit, r.pick(methods), created, "paid", ref(pN), "Deposit"));
			int rest = e.paid - deposit;
			if (rest > 0) {
				pN++;
				payments.add(new Payment("pay-" + pN, e.id, e.schoolId, e.studentId, rest, r.pick(methods), startOf(localDay(created).plusDays(28)),
						"paid", ref(pN), "Instalment 1"));
			}
			int bal = e.total - e.paid;
			if (bal > 0 && !e.stage.equals("licensed")) {
				LocalDate due = t0.plusDays(e.id.equals("enr-05") || e.id.equals("enr-13") || e.id.equals("enr-19") ? -6 : 4 + r.floor(20));
				pN++;
				payments.add(new Payment("pay-" + pN, e.id, e.schoolId, e.studentId, bal, "card", startOf(due), due.isBefore(t0) ? "overdue" : "due",
						"—", "Final instalment"));
			}
		}

		events.sort(Comparator.comparing(Event::start)); // stable, like Array.prototype.sort
		return new Result(students, enrolments, events, payments);
	}

	/* ------------------------------------------------------------------ */

	@FunctionalInterface
	private interface Placer {

		void at(Enrolment e, LocalDate day, String status);
	}

	private Map<String, Integer> makeSkills(Prng r, double level) {
		Map<String, Integer> s = new LinkedHashMap<>();
		for (String k : SKILL_KEYS) {
			s.put(k, (int) Math.max(0, Math.min(5, Math.round(level + (r.next() - 0.5) * 2))));
		}
		return s;
	}

	private static Map<String, Integer> skillMap(int... v) {
		Map<String, Integer> s = new LinkedHashMap<>();
		for (int i = 0; i < SKILL_KEYS.size(); i++) {
			s.put(SKILL_KEYS.get(i), v[i]);
		}
		return s;
	}

	/** JavaScript's Date#setMonth: day-of-month overflows into the next month (31 Jan + 1 month = 3 Mar). */
	static LocalDate jsAddMonths(LocalDate d, int months) {
		return d.withDayOfMonth(1).plusMonths(months).plusDays(d.getDayOfMonth() - 1L);
	}

	private static LocalDate weekday(LocalDate d) {
		return d.getDayOfWeek() == DayOfWeek.SUNDAY ? d.plusDays(1) : d;
	}

	private static String ref(int pN) {
		return "PH-" + Integer.toString(48213 + pN * 37, 36).toUpperCase();
	}

	static String lessonTitle(String cls) {
		return switch (cls) {
			case "A" -> "Motorcycle lesson";
			case "B1" -> "Three-wheeler lesson";
			case "C" -> "Heavy vehicle lesson";
			default -> "Car lesson";
		};
	}

	private Instant at(LocalDate day, int h, int m) {
		return day.atTime(h, m).atZone(zone).toInstant();
	}

	private Instant startOf(LocalDate day) {
		return day.atStartOfDay(zone).toInstant();
	}

	private LocalDate localDay(Instant i) {
		return i.atZone(zone).toLocalDate();
	}

	private static <T> T find(List<T> xs, Predicate<T> p) {
		return xs.stream().filter(p).findFirst().orElseThrow();
	}

	static BigDecimal money(int v) {
		return BigDecimal.valueOf(v);
	}
}
