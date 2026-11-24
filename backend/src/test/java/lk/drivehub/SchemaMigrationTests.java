package lk.drivehub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs every Flyway migration against MySQL 8.4 and checks the schema enforces the rules the
 * plan puts in the database. Context start-up also runs Hibernate's {@code ddl-auto=validate}.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@Transactional
class SchemaMigrationTests {

	@Autowired
	Flyway flyway;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void allMigrationsApplied() {
		var applied = flyway.info().applied();
		assertThat(applied).hasSize(28);
		assertThat(flyway.info().pending()).isEmpty();
	}

	@Test
	void everyPlannedTableExists() {
		List<String> tables = jdbc.queryForList(
				"SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()", String.class);
		assertThat(tables).contains("user_account", "otp_challenge", "refresh_token", "membership", "plan", "sales_lead",
				"licence_rule", "school", "school_language", "school_class", "school_photo", "branch", "school_settings",
				"staff_member", "instructor", "instructor_language", "instructor_class", "instructor_availability",
				"instructor_leave", "vehicle", "vehicle_document", "training_package", "review", "student", "guardian",
				"consent", "data_request", "enrolment", "enrolment_skill", "stage_transition", "calendar_event",
				"event_attendee", "event_focus", "lesson_skill_rating", "lesson_note", "instalment", "payment",
				"payment_allocation", "gateway_notification", "notification_outbox", "notice", "notification_pref",
				"idempotency_key", "event_publication", "event_publication_archive", "town");
	}

	@Test
	void tablesUseUtf8mb4ForSinhalaAndTamil() {
		List<String> collations = jdbc.queryForList("""
				SELECT DISTINCT table_collation FROM information_schema.tables
				WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'""", String.class);
		assertThat(collations).allMatch(c -> c.startsWith("utf8mb4"));
	}

	@Test
	void referenceDataIsSeeded() {
		assertThat(jdbc.queryForList("SELECT code FROM plan ORDER BY price", String.class))
			.containsExactly("starter", "growth", "multi");
		assertThat(jdbc.queryForObject(
				"SELECT rule_value FROM licence_rule WHERE rule_key = 'noviceMonthlyCap' AND school_id IS NULL AND cls IS NULL",
				Integer.class)).isEqualTo(40);
	}

	@Test
	void checkConstraintsRejectBadValues() {
		insertSchool("aaaaaaaa-0000-7000-8000-000000000001", "test-school", "DMT/T/1");
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO school_settings (school_id, deposit_percent, created_at, updated_at)
				VALUES (UUID_TO_BIN('aaaaaaaa-0000-7000-8000-000000000001'), 101, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))"""))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_school_settings_deposit");
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO calendar_event (id, school_id, type, title, start_at, end_at, created_at, updated_at)
				VALUES (UUID_TO_BIN('aaaaaaaa-0000-7000-8000-0000000000e1'), UUID_TO_BIN('aaaaaaaa-0000-7000-8000-000000000001'),
				        'theory', 'Backwards', '2026-11-20 10:00:00', '2026-11-20 09:00:00', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))"""))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_calendar_event_time");
	}

	@Test
	void schoolSettingsDefaultsMatchTheApprovedUi() {
		insertSchool("aaaaaaaa-0000-7000-8000-000000000002", "defaults-school", "DMT/T/2");
		jdbc.update("""
				INSERT INTO school_settings (school_id, created_at, updated_at)
				VALUES (UUID_TO_BIN('aaaaaaaa-0000-7000-8000-000000000002'), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""");
		var row = jdbc.queryForMap("""
				SELECT cancel_cutoff_hours, deposit_percent, booking_balance_limit, lesson_minutes
				FROM school_settings WHERE school_id = UUID_TO_BIN('aaaaaaaa-0000-7000-8000-000000000002')""");
		assertThat(((Number) row.get("cancel_cutoff_hours")).intValue()).isEqualTo(12);
		assertThat(((Number) row.get("deposit_percent")).intValue()).isEqualTo(30);
		assertThat(((Number) row.get("booking_balance_limit")).intValue()).isEqualTo(25000);
		assertThat(((Number) row.get("lesson_minutes")).intValue()).isEqualTo(60);
	}

	@Test
	void platformReviewsNeedAnEnrolmentButImportedOnesDoNot() {
		insertSchool("aaaaaaaa-0000-7000-8000-000000000003", "review-school", "DMT/T/3");
		String insert = """
				INSERT INTO review (id, school_id, enrolment_id, source, author, rating, body, cls, created_at, updated_at)
				VALUES (UUID_TO_BIN(?), UUID_TO_BIN('aaaaaaaa-0000-7000-8000-000000000003'), NULL, ?, 'A. B.', 5, 'Good', 'B',
				        UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""";
		jdbc.update(insert, "dddddddd-0000-7000-8000-000000000001", "imported");
		assertThatThrownBy(() -> jdbc.update(insert, "dddddddd-0000-7000-8000-000000000002", "platform"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_review_source_enrolment");
	}

	@Test
	void membershipIsUniqueEvenWithoutASchool() {
		jdbc.update("""
				INSERT INTO user_account (id, email, display_name, created_at, updated_at)
				VALUES (UUID_TO_BIN('bbbbbbbb-0000-7000-8000-000000000001'), 'admin@example.lk', 'Admin', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""");
		String insert = """
				INSERT INTO membership (id, user_id, role, created_at)
				VALUES (UUID_TO_BIN(?), UUID_TO_BIN('bbbbbbbb-0000-7000-8000-000000000001'), 'PLATFORM_ADMIN', UTC_TIMESTAMP(6))""";
		jdbc.update(insert, "cccccccc-0000-7000-8000-000000000001");
		assertThatThrownBy(() -> jdbc.update(insert, "cccccccc-0000-7000-8000-000000000002"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void staffRolesNeedASchool() {
		jdbc.update("""
				INSERT INTO user_account (id, phone, display_name, created_at, updated_at)
				VALUES (UUID_TO_BIN('bbbbbbbb-0000-7000-8000-000000000002'), '+94770000002', 'Owner', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""");
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO membership (id, user_id, role, created_at)
				VALUES (UUID_TO_BIN('cccccccc-0000-7000-8000-000000000003'), UUID_TO_BIN('bbbbbbbb-0000-7000-8000-000000000002'), 'SCHOOL_OWNER', UTC_TIMESTAMP(6))"""))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_membership_scope");
	}

	private void insertSchool(String id, String slug, String dmtReg) {
		jdbc.update("""
				INSERT INTO school (id, slug, name, town, district, dmt_reg, phone, monogram, plan_id, created_at, updated_at)
				VALUES (UUID_TO_BIN(?), ?, 'Test School', 'Nugegoda', 'Colombo', ?, '011 000 0000', 'TS',
				        (SELECT id FROM plan WHERE code = 'starter'), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", id, slug, dmtReg);
	}
}
