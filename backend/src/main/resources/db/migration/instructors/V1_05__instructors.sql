-- instructors: people who teach, their DMT instructor licence, weekly hours and leave.

CREATE TABLE instructor (
    id              BINARY(16)   NOT NULL,
    school_id       BINARY(16)   NOT NULL,
    branch_id       BINARY(16)   NOT NULL,
    user_id         BINARY(16)   NULL,
    name            VARCHAR(120) NOT NULL,
    gender          VARCHAR(6)   NOT NULL,
    phone           VARCHAR(16)  NULL,
    licence_no      VARCHAR(30)  NOT NULL,
    licence_expiry  DATE         NOT NULL,
    rating          DECIMAL(2,1) NOT NULL DEFAULT 0,
    years           TINYINT      NOT NULL DEFAULT 0,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_instructor_school (school_id),
    UNIQUE KEY uk_instructor_licence (licence_no),
    CONSTRAINT fk_instructor_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_instructor_branch FOREIGN KEY (branch_id) REFERENCES branch (id), -- cross-module
    CONSTRAINT fk_instructor_user FOREIGN KEY (user_id) REFERENCES user_account (id), -- cross-module
    CONSTRAINT ck_instructor_gender CHECK (gender IN ('female', 'male'))
);

CREATE TABLE instructor_language (
    instructor_id BINARY(16) NOT NULL,
    locale        VARCHAR(2) NOT NULL,
    PRIMARY KEY (instructor_id, locale),
    CONSTRAINT fk_instructor_language FOREIGN KEY (instructor_id) REFERENCES instructor (id) ON DELETE CASCADE,
    CONSTRAINT ck_instructor_language CHECK (locale IN ('en', 'si', 'ta'))
);

CREATE TABLE instructor_class (
    instructor_id BINARY(16) NOT NULL,
    cls           VARCHAR(3) NOT NULL,
    PRIMARY KEY (instructor_id, cls),
    CONSTRAINT fk_instructor_class FOREIGN KEY (instructor_id) REFERENCES instructor (id) ON DELETE CASCADE,
    CONSTRAINT ck_instructor_class CHECK (cls IN ('A', 'B', 'B1', 'C'))
);

-- Open weekly windows, in business time (Asia/Colombo). The UI's grid (Early 6-9, Morning 9-12,
-- Afternoon 1-4, Evening 4-7) is stored as one row per open cell. Booking must fall inside an
-- open window (approved decision: availability is enforced).
CREATE TABLE instructor_availability (
    id             BINARY(16) NOT NULL,
    instructor_id  BINARY(16) NOT NULL,
    weekday        TINYINT    NOT NULL COMMENT 'ISO 1 = Monday .. 7 = Sunday',
    start_time     TIME       NOT NULL,
    end_time       TIME       NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_instructor_availability (instructor_id, weekday, start_time),
    CONSTRAINT fk_instructor_availability FOREIGN KEY (instructor_id) REFERENCES instructor (id) ON DELETE CASCADE,
    CONSTRAINT ck_instructor_availability_day CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT ck_instructor_availability_time CHECK (end_time > start_time)
);

CREATE TABLE instructor_leave (
    id             BINARY(16)   NOT NULL,
    instructor_id  BINARY(16)   NOT NULL,
    school_id      BINARY(16)   NOT NULL,
    leave_date     DATE         NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'requested',
    reason         VARCHAR(200) NULL,
    decided_by     BINARY(16)   NULL,
    decided_at     DATETIME(6)  NULL,
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NOT NULL,
    version        BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_instructor_leave_day (instructor_id, leave_date),
    KEY ix_instructor_leave_school (school_id, status),
    CONSTRAINT fk_instructor_leave_instructor FOREIGN KEY (instructor_id) REFERENCES instructor (id) ON DELETE CASCADE,
    CONSTRAINT ck_instructor_leave_status CHECK (status IN ('requested', 'approved', 'rejected', 'withdrawn'))
);
