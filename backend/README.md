# drivehub-api

Backend for **DriveHub LK**, the multi-tenant driving-school platform. The frontend is in `../frontend`;
its `docs/backend-plan.md` is the approved design this backend follows.

- Java 21 · Spring Boot 4.1 · Spring Modulith 2.1 (modular monolith) · MySQL 8.4 · Flyway · Maven
- All endpoints are under `/api/v1`. Errors are RFC 7807 problem details with `code` and `requestId`.
- Field names in responses match the frontend's `src/lib/types.ts`.

## Run it locally

Requirements: JDK 21, Docker Desktop running.

```bash
./mvnw spring-boot:run        # starts MySQL from compose.yaml, migrates, serves :8080
```

| URL | What |
|---|---|
| http://localhost:8080/api/v1/meta | API name, version, server "now" and "today" (Asia/Colombo) |
| http://localhost:8080/swagger-ui.html | Interactive API docs (spec at `/v3/api-docs`) |
| http://localhost:8080/actuator/health | Health (liveness/readiness groups) |
| http://localhost:8080/actuator/modulith | Module structure |
| http://localhost:8081 | Adminer DB browser: server `mysql`, user `drivehub_app`, password `drivehub_local`, db `drivehub` |

MySQL is published on host port **3307** (not 3306) so it doesn't clash with a locally installed
MySQL. Connect from a desktop client with `localhost:3307`.

The `local` profile is the default. MySQL keeps running when the app stops
(`lifecycle-management: start-only`); stop it with `docker compose down` (add `-v` to wipe data).

## Demo data and sign-in (local profile)

`DemoSeeder` (module `devdata`) fills an empty database with the same story as the browser demo:
8 schools (7 listed, 1 pending), branches, instructors, vehicles, packages, reviews, and
40 students with their enrolments, lessons and payments generated for **today** by
`DemoGenerator`, a Java port of the frontend's `buildSeed()` (`DemoGeneratorParityTests` proves they
match). Every instructor works Monday to Saturday, 6 am to 7 pm. IDs are stable (`DemoIds.of("sch-01")`).

| Demo account | Sign in with |
|---|---|
| Student: Dilini Fernando | 072 564 8768 + code 246810 |
| School owner: Pradeep Rodrigo (Lanka Drive Academy) | 077 100 0001 + code 246810 |
| Front desk: Nirosha Silva | 077 100 0003 + code 246810 |
| Instructor: Chandani Perera | 077 100 0002 + code 246810 |
| Platform admin: Nadia | admin@drivehub.lk / drivehub-admin |

Any other seeded student can sign in with their phone (the first sign-in links their profile).

- Fresh demo for today: start with `--drivehub.seed.reset-on-start=true`
  (`./mvnw spring-boot:run -Dspring-boot.run.arguments=--drivehub.seed.reset-on-start=true`).
- Or wipe everything: `docker compose down -v`.

### No SMS provider or PayHere credentials yet

- **SMS**: `drivehub.sms.gateway=log`. Every message goes through the outbox (`notification_outbox`)
  and the `log` gateway "delivers" it by writing it to the log; locally every sign-in code is
  `246810` (`drivehub.auth.otp.fixed-code`). **Read what would have reached each phone at
  <http://localhost:8080/api/v1/dev/inbox>** (refreshes itself; `?phone=0725648768` for one person;
  JSON at `/api/v1/dev/outbox`). A provider plugs in by implementing `SmsGateway`
  (`notifications/internal`); nothing else changes.
- **Payments**: `drivehub.payments.gateway=local`. The frontend's checkout screen completes the
  payment through `POST /me/payments/{id}/complete-local`. `PayHereGateway` + `/webhooks/payhere`
  (hash and signature checks unit-tested) switch on with `drivehub.payments.gateway=payhere` and
  `drivehub.payments.payhere.{merchant-id,merchant-secret,sandbox,return-url,cancel-url,notify-url}`.

### Notifications and background jobs

Messages are written to the outbox in the same transaction as the change (a rolled-back booking
sends nothing) and sent right after commit, with retries after 1, 5 and 25 minutes. Templates are
in English, Sinhala and Tamil (`src/main/resources/notifications/templates_{en,si,ta}.properties`;
the Sinhala and Tamil wording needs a native speaker's review) and are chosen by the student's
language. Each row has a kind:

| Kind | Examples | Rules |
|---|---|---|
| `transactional` | sign-in code, receipt, lesson booked/cancelled, school approved | always sent |
| `reminder` | the jobs below | skipped if the student turned SMS reminders off, or the school used its plan's SMS for the month |
| `school` | "Send SMS", "Remind N overdue" | skipped when the school's monthly SMS are used up |
| `staff` | document / licence expiry alerts to owners | counted, never blocked |

Skipped messages stay in the outbox with the reason (`opted-out`, `over-allowance`).

| Job (`GET /api/v1/dev/jobs`) | When (Colombo time) | Sends |
|---|---|---|
| `lesson-reminders` | every 5 min | 24 h and 2 h before each lesson; 24 h before DMT/NTMI appointments |
| `deadline-reminders` | hourly 08:05–20:05 | medical / learner's permit expiring in 30, 14, 3 days (uses the rule library) |
| `overdue-reminders` | hourly 09:10–19:10 | the day after an instalment's due date, and a week later |
| `vehicle-document-alerts` | hourly 07:30–20:30 | revenue licence, insurance, emission: 30, 14, 3 days before and once when expired |
| `instructor-licence-alerts` | hourly 07:30–20:30 | instructor licence: same steps |
| `account-deletion` | hourly at :20 | erases accounts whose deletion grace period (7 days) is over |

Every job is idempotent (dedupe keys) and holds a MySQL named lock, so it never sends twice even
with several API instances. Run one now instead of waiting:
`curl -X POST localhost:8080/api/v1/dev/jobs/lesson-reminders`. Dev tools (`/api/v1/dev/**`) exist
only with `drivehub.dev-tools=true` (local profile).

## Public endpoints (no sign-in)

| Method | Path (under `/api/v1`) | Used by |
|---|---|---|
| GET | `/public/schools?cls=&town=&lang=&female=&sort=` | Search page, home "schools near you" |
| GET | `/public/schools/{slug}` | School profile (school, branches, instructors, packages) |
| GET | `/public/schools/{slug}/reviews?cls=` | School profile reviews |
| GET | `/public/reviews/featured?limit=6` | Home page reviews |
| GET | `/public/stats` | Home page stats and category cards |
| POST | `/public/leads` | For Schools "Book a demo" form |

Only `active` schools and visible packages are public; anything else returns 404. Responses
are cacheable for 60 s.

## Signed-in endpoints

Send `Authorization: Bearer <accessToken>`. Access tokens last 15 minutes; `POST /auth/refresh`
(HttpOnly cookie `dh_refresh`, rotated on every use, stolen-token detection) issues a new one.

| Area | Endpoints (under `/api/v1`) |
|---|---|
| Auth | `POST /auth/otp/request`, `POST /auth/otp/verify`, `POST /auth/password` (admins), `POST /auth/refresh`, `POST /auth/logout`, `GET /auth/me`, `GET /auth/demo-accounts` (local only) |
| Portal data | `GET /me/portal`, `GET /schools/{id}/portal`, `GET /instructor/me/portal`, `GET /admin/portal`: the frontend's DemoData shape, filtered to the caller |
| Student | `POST /me/enrolments`, `GET /me/enrolments/{id}/slots?date=`, `POST /me/lessons`, `POST /me/payments`, `POST /me/payments/{id}/complete-local` |
| Student privacy | `GET`/`PUT /me/notification-prefs` (SMS reminders), `PUT /me/consents/{schoolId}` (share details with a school), `GET /me/data-export` (JSON file, full NIC), `POST /me/data-requests` (`{"type":"delete"}`) |
| School office | `POST /schools/{id}/enrolments` (walk-in), `POST /schools/{id}/enrolments/{eid}/stage`, `POST /schools/{id}/enrolments/{eid}/payments` (desk), `POST /schools/{id}/lessons`, `POST /schools/{id}/vehicles` (add), `PUT /schools/{id}/vehicles/{vid}` (details + document expiry dates), `PATCH /schools/{id}/vehicles/{vid}` (status) |
| Calendar | `POST /events/{id}/cancel`, `POST /events/{id}/attendance` |
| Instructor | `POST /instructor/me/lessons/{id}/complete`, `GET`/`PUT /instructor/me/availability`, `POST /instructor/me/leave` |
| Owner tools | `PUT /schools/{id}/settings` (cut-off, deposit %, balance limit; owner only), `PATCH /schools/{id}/profile` (tagline), `POST /schools/{id}/packages` (add), `PUT /schools/{id}/packages/{pid}` (edit; enrolled students keep their price), `PATCH /schools/{id}/packages/{pid}` (visible), `POST /schools/{id}/leave/{leaveId}/decision`, `POST /schools/{id}/enrolments/{eid}/reminder`, `POST /schools/{id}/payments/reminders` |
| Admin | `POST /admin/schools/{id}/status` (approve `active`, `rejected`, `suspended`; the owner is told by SMS), `GET`/`PUT /admin/plans`, `GET`/`PUT /admin/licence-rules` (new defaults take effect today; history kept), `GET /admin/audit?schoolId=&limit=` |
| School set-up | `POST`/`PUT /schools/{id}/branches[/{bid}]` (owner), `POST /schools/{id}/staff`, `PUT`/`DELETE /schools/{id}/staff/{sid}` (owner; staff sign in with their mobile at once), `POST`/`PUT /schools/{id}/instructors[/{iid}]`, `DELETE /schools/{id}/instructors/{iid}` (owner; refused while they have students or lessons), `DELETE /schools/{id}/vehicles/{vid}` (retire; refused while it has lessons), `PATCH /schools/{id}/profile` (tagline, about, phone, languages, photos, years) |
| Student file | `PUT /schools/{id}/students/{sid}` (correct details, guardian; needs the student's consent), `PUT /schools/{id}/enrolments/{eid}/instructor`, `PUT .../package` (balance recalculated), `POST .../cancel`, `POST .../result` (written/trial pass or fail), `POST /schools/{id}/payments/{pid}/refund` (owner/accountant) |
| Calendar (more) | `POST /schools/{id}/appointments` (theory class, DMT written test, trial, NTMI medical), `POST /events/{id}/reschedule`, `POST /events/{id}/result`; office staff can cancel any appointment |
| Learner account | `PATCH /me/profile` (name, town, language for app and SMS), `POST /me/enrolments/{eid}/review` (after a completed lesson, once), `POST /me/school-application` (register a new school: pending, the applicant is its owner). Guardians sign in with their mobile and see the student app read-only |
| Admin (more) | `GET`/`POST /admin/admins`, `DELETE /admin/admins/{uid}`, `POST /auth/password/change`, `PATCH /admin/leads/{id}` (status, note), `GET`/`PUT /admin/schools/{id}/licence-rules` (a school's own values; null = default). Approving a school gives its owner a sign-in |
| Dev (local only) | `GET /dev/inbox` (HTML), `GET /dev/outbox`, `GET /dev/jobs`, `POST /dev/jobs/{name}` |

**Privacy.** When a student stops sharing with a school, that school's portal shows their name only
(phone, NIC and the rest read "Not shared") and staff can't SMS them by hand; lesson and payment
messages still go. "Delete my account" waits 7 days (`drivehub.privacy.deletion-grace`), then erases
the student's details and closes the account (signed out everywhere; the number can register again).
Enrolments and payments stay, because schools must keep them by law.

**Hardening.** Requests are rate-limited per client IP (`drivehub.rate-limit.*`: sign-in 30/min,
public forms 10/min, everything else 600/min; 429 `rate-limited` with `Retry-After`), on top of
the per-phone OTP limit. Who changed what is recorded in `audit_log` (school status, plans, rule
library, settings, packages added, edited, shown or hidden, vehicles added, edited or set to maintenance, leave decisions, desk payments, consent,
data export and deletion). NICs are AES-256-GCM encrypted with an HMAC for duplicate checks.

Booking refusals are `422 slot-unavailable` with `problems` (the frontend's codes plus
`instructor_unavailable` / `instructor_leave`). Bookings lock instructor, vehicle and student rows;
the connection pool runs at READ COMMITTED so the clash check sees what others just committed.

## Test

```bash
./mvnw verify
```

Runs everything against a throwaway MySQL 8.4 container (Testcontainers), so Docker must be running:

- `ModularityTests`: fails if a module uses another module's internals; writes diagrams to
  `target/spring-modulith-docs`.
- `SchemaMigrationTests`: applies all Flyway migrations, Hibernate validates the mapping, and the
  database rules are exercised (CHECK constraints, uniqueness, defaults, reference data).
- `ApiFoundationTests`: `/api/v1` prefix, request IDs, problem-detail errors, validation format,
  CORS for `http://localhost:3000`, OpenAPI.
- `PublicMarketplaceTests`: the public endpoints against the demo catalogue. Expected values are
  what the approved frontend shows today, so a failure means users would see something different.
- `AuthFlowTests`, `EnrolmentFlowTests`, `BookingTests`, `PortalAccessTests`: sign-in and token
  rotation, online/walk-in enrolment, payments, stage changes, the intake cap, booking rules,
  instructor hours and leave, tenant isolation, and 12 parallel bookings of one slot (exactly one wins).
- `VehicleEditingTests`, `PackageEditingTests`: adding and editing vehicles (school office) and packages
  (owner only), every field's check, duplicate plates, a branch from another school.
- `SchoolSetupTests`, `EnrolmentChangesTests`, `AppointmentTests`, `LearnerAccountTests`, `AdminToolsTests`: staff and
  instructor sign-in, branches, profile, search by class, enrolment changes, refunds, retiring vehicles, exams and theory
  classes, rescheduling, results and pass rate, student details, guardians, reviews, admin team, leads, school rules,
  school registration.
- `OwnerToolsTests`: booking rules (owner only, slider ranges), the per-school balance limit blocking
  bookings, tagline, hidden packages, staff roster, leave approval, SMS reminders.
- `AdminPlatformTests`: plans, the rule library (a lower cap refuses a walk-in at once), the approval
  workflow and its SMS + audit, the overview figures.
- `NotificationsTests`: outbox dedupe, opt-out, plan allowance, dispatch, and every reminder / alert job.
- `PrivacyTests`: consent enforced in the school portal, data export, account deletion end to end.
- `TenantIsolationTests`: another school's owner calls **every** school-scoped endpoint with that
  school's real ids and valid bodies and gets 403/404 with nothing changed; a guard fails when a new
  school-scoped endpoint has no case.
- `BookingLoadTests`: 120 concurrent bookings for 6 slots: exactly 6 win, no overlaps, p95 printed
  (about 100–200 ms on a laptop).
- `DemoGeneratorParityTests`, `SlotRulesTests`, `PayHereSignatureTests`, `NotificationTemplatesTests`
  (every template in en/si/ta with the same placeholders), `RateLimitFilterTests`: unit tests.

The JVM runs in UTC (`DrivehubApiApplication#useUtc`, `-Duser.timezone=UTC` in the pom) so JDBC
never shifts dates or times; business rules use `BusinessZone` (Asia/Colombo).

## Layout

```
src/main/java/lk/drivehub/
  shared/      open module: config, error handling, request IDs, BaseEntity (UUIDv7 + audit + version)
  system/      /meta
  <module>/           one package per business module, each with package-info.java
  <module>/*.java     the module's public API (interfaces + view records) that other modules may use
  <module>/internal/  entities, repositories, services, controllers: private to the module
src/main/resources/db/migration/<module>/   Flyway SQL, versions are global (see its README)
```

Business modules from the plan: `identity`, `tenancy`, `catalogue`, `fleet`, `instructors`,
`learners`, `enrolment`, `scheduling`, `billing`, `notifications`, `platform`, `reporting`.
Migrations V1.01–V1.28. Code: `identity`, `learners`, `enrolment`, `billing`, `scheduling`,
`fleet`, `instructors`, `notifications` (SMS outbox; WhatsApp/push later), `tenancy`, `catalogue`,
`platform`, `portal` (frontend read models, admin approval, data export) and `devdata` (local demo
seeder). `shared` also holds the audit trail, the job runner and the rate limiter.

## Conventions

- **Time**: store instants in UTC (`DATETIME(6)`); decide "today" / "this month" with `BusinessZone`
  (Asia/Colombo). Inject `Clock`; never call `Instant.now()`.
- **Tenancy**: every school-owned table has `school_id`; every query for school data takes the
  school ID from the caller's membership, never from the request body. Another school's record
  returns 404, not 403.
- **Errors**: throw `NotFoundException`, `BusinessRuleException` (422, with machine codes the UI
  maps, e.g. `problems: ["instructor_busy"]`) or `ConflictException`. Don't return error bodies by hand.
- **Schema**: Flyway owns it (`ddl-auto=validate`). Never edit an applied migration.
- **Modules** talk through their public API package or Spring application events, never through
  another module's repositories.
