package lk.drivehub.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 9 load check on the booking path: 120 concurrent requests for 6 slots (20 per slot) through
 * a 24-thread pool, the way a busy Monday morning at the desk plus students' phones would hit it.
 * Exactly one booking per slot wins, nothing double-books, and the slowest requests stay fast.
 */
@ApiTest
class BookingLoadTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	record Result(int status, long millis) {
	}

	@Test
	void concurrentBookingsNeverDoubleBookAndStayFast() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		LocalDate day = LocalDate.now(COLOMBO).plusWeeks(14).with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY));
		int[] hours = { 6, 7, 9, 10, 14, 16 };
		int perSlot = 20;
		List<String> bodies = new ArrayList<>();
		for (int h : hours) {
			String start = day.atTime(LocalTime.of(h, 0)).atZone(COLOMBO).toInstant().toString();
			for (int i = 0; i < perSlot; i++) {
				bodies.add("""
						{"enrolmentId":"%s","start":"%s","instructorId":"%s","vehicleId":"%s"}""".formatted(Api.id("enr-01"), start, Api.id("ins-02"),
						Api.id("veh-02")));
			}
		}
		Collections.shuffle(bodies, new java.util.Random(7));
		var pool = Executors.newFixedThreadPool(24);
		var go = new CountDownLatch(1);
		List<Future<Result>> futures = new ArrayList<>();
		for (String body : bodies) {
			Callable<Result> call = () -> {
				go.await();
				long t0 = System.nanoTime();
				int s = mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(body))
					.andReturn().getResponse().getStatus();
				return new Result(s, (System.nanoTime() - t0) / 1_000_000);
			};
			futures.add(pool.submit(call));
		}
		Instant from = day.atStartOfDay(COLOMBO).toInstant();
		Instant to = day.plusDays(1).atStartOfDay(COLOMBO).toInstant();
		try {
			go.countDown();
			List<Result> results = new ArrayList<>();
			for (var f : futures) {
				results.add(f.get());
			}
			pool.shutdown();
			assertThat(results).filteredOn(r -> r.status() == 201).hasSize(hours.length);
			assertThat(results).filteredOn(r -> r.status() != 201).allMatch(r -> r.status() == 422);
			Integer overlaps = jdbc.queryForObject("""
					SELECT COUNT(*) FROM calendar_event a JOIN calendar_event b ON a.id < b.id
					  AND a.instructor_id = b.instructor_id AND a.start_at < b.end_at AND b.start_at < a.end_at
					WHERE a.status = 'scheduled' AND b.status = 'scheduled' AND a.start_at >= ? AND a.start_at < ?""", Integer.class,
					Timestamp.from(from), Timestamp.from(to));
			assertThat(overlaps).isZero();
			List<Long> times = results.stream().map(Result::millis).sorted().toList();
			long p95 = times.get((int) Math.ceil(times.size() * 0.95) - 1);
			System.out.printf("Booking load: %d requests, p50 %d ms, p95 %d ms, max %d ms%n", times.size(), times.get(times.size() / 2), p95,
					times.get(times.size() - 1));
			assertThat(p95).as("p95 latency (ms)").isLessThan(5_000);
		}
		finally {
			pool.shutdownNow();
			jdbc.update("DELETE FROM calendar_event WHERE school_id = ? AND enrolment_id = ? AND start_at >= ? AND start_at < ?",
					UuidBytes.of(Api.id("sch-01")), UuidBytes.of(Api.id("enr-01")), Timestamp.from(from), Timestamp.from(to));
		}
	}
}
