-- scheduling: one calendar for lessons, theory classes, exams, medicals and simulator sessions.
-- Deadlines (medical / permit expiry, earliest trial) are computed, never stored.
-- Double booking is prevented in the booking transaction: lock instructor, vehicle and student
-- rows (in that order) with SELECT ... FOR UPDATE, check overlaps, then insert.

CREATE TABLE calendar_event (
    id             BINARY(16)   NOT NULL,
    school_id      BINARY(16)   NOT NULL,
    type           VARCHAR(12)  NOT NULL,
    title          VARCHAR(160) NOT NULL,
    start_at       DATETIME(6)  NOT NULL,
    end_at         DATETIME(6)  NOT NULL,
    status         VARCHAR(12)  NOT NULL DEFAULT 'scheduled',
    student_id     BINARY(16)   NULL,
    enrolment_id   BINARY(16)   NULL,
    instructor_id  BINARY(16)   NULL,
    vehicle_id     BINARY(16)   NULL,
    branch_id      BINARY(16)   NULL,
    pickup         VARCHAR(160) NULL,
    capacity       SMALLINT     NULL COMMENT 'theory classes',
    note           VARCHAR(500) NULL,
    booked_by      BINARY(16)   NULL,
    cancelled_at   DATETIME(6)  NULL,
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NOT NULL,
    version        BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_calendar_event_school (school_id, start_at),
    KEY ix_calendar_event_instructor (instructor_id, start_at),
    KEY ix_calendar_event_vehicle (vehicle_id, start_at),
    KEY ix_calendar_event_student (student_id, start_at),
    KEY ix_calendar_event_enrolment (enrolment_id, type, status),
    CONSTRAINT fk_calendar_event_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_calendar_event_student FOREIGN KEY (student_id) REFERENCES student (id), -- cross-module
    CONSTRAINT fk_calendar_event_enrolment FOREIGN KEY (enrolment_id) REFERENCES enrolment (id), -- cross-module
    CONSTRAINT fk_calendar_event_instructor FOREIGN KEY (instructor_id) REFERENCES instructor (id), -- cross-module
    CONSTRAINT fk_calendar_event_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id), -- cross-module
    CONSTRAINT fk_calendar_event_branch FOREIGN KEY (branch_id) REFERENCES branch (id), -- cross-module
    CONSTRAINT ck_calendar_event_type CHECK (type IN ('lesson', 'theory', 'written', 'trial', 'medical', 'simulator')),
    CONSTRAINT ck_calendar_event_status CHECK (status IN ('scheduled', 'completed', 'no_show', 'cancelled')),
    CONSTRAINT ck_calendar_event_time CHECK (end_at > start_at),
    CONSTRAINT ck_calendar_event_lesson CHECK (type <> 'lesson' OR (enrolment_id IS NOT NULL AND instructor_id IS NOT NULL))
);

CREATE TABLE event_attendee (
    event_id    BINARY(16) NOT NULL,
    student_id  BINARY(16) NOT NULL,
    PRIMARY KEY (event_id, student_id),
    KEY ix_event_attendee_student (student_id),
    CONSTRAINT fk_event_attendee_event FOREIGN KEY (event_id) REFERENCES calendar_event (id) ON DELETE CASCADE,
    CONSTRAINT fk_event_attendee_student FOREIGN KEY (student_id) REFERENCES student (id) -- cross-module
);

CREATE TABLE event_focus (
    event_id   BINARY(16)  NOT NULL,
    skill_key  VARCHAR(20) NOT NULL,
    PRIMARY KEY (event_id, skill_key),
    CONSTRAINT fk_event_focus_event FOREIGN KEY (event_id) REFERENCES calendar_event (id) ON DELETE CASCADE,
    CONSTRAINT ck_event_focus_key CHECK (skill_key IN (
        'mirrors', 'movingOff', 'steering', 'reverseParking', 'lManoeuvre', 'roadRules', 'speed', 'junctions'))
);

-- What the instructor recorded at the end of a lesson (history; enrolment_skill holds the current value).
CREATE TABLE lesson_skill_rating (
    event_id   BINARY(16)  NOT NULL,
    skill_key  VARCHAR(20) NOT NULL,
    score      TINYINT     NOT NULL,
    PRIMARY KEY (event_id, skill_key),
    CONSTRAINT fk_lesson_skill_rating_event FOREIGN KEY (event_id) REFERENCES calendar_event (id) ON DELETE CASCADE,
    CONSTRAINT ck_lesson_skill_rating_key CHECK (skill_key IN (
        'mirrors', 'movingOff', 'steering', 'reverseParking', 'lManoeuvre', 'roadRules', 'speed', 'junctions')),
    CONSTRAINT ck_lesson_skill_rating_score CHECK (score BETWEEN 0 AND 5)
);

CREATE TABLE lesson_note (
    event_id    BINARY(16)    NOT NULL,
    note        VARCHAR(1000) NOT NULL COMMENT 'instructor note shown to the student',
    created_at  DATETIME(6)   NOT NULL,
    PRIMARY KEY (event_id),
    CONSTRAINT fk_lesson_note_event FOREIGN KEY (event_id) REFERENCES calendar_event (id) ON DELETE CASCADE
);
