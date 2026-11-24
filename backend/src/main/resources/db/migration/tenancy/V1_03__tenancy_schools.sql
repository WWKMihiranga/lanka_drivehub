-- tenancy: schools (tenants), their branches, settings and staff roster.

CREATE TABLE school (
    id            BINARY(16)   NOT NULL,
    slug          VARCHAR(80)  NOT NULL,
    name          VARCHAR(160) NOT NULL,
    tagline       VARCHAR(200) NOT NULL DEFAULT '',
    about         TEXT         NULL,
    town          VARCHAR(80)  NOT NULL,
    district      VARCHAR(80)  NOT NULL,
    dmt_reg       VARCHAR(40)  NOT NULL COMMENT 'DMT registration number',
    verified      BOOLEAN      NOT NULL DEFAULT FALSE,
    status        VARCHAR(20)  NOT NULL DEFAULT 'pending',
    rating        DECIMAL(2,1) NOT NULL DEFAULT 0 COMMENT 'average of published reviews',
    review_count  INT          NOT NULL DEFAULT 0,
    pass_rate     TINYINT      NOT NULL DEFAULT 0 COMMENT 'first-try pass %, 0-100',
    years_active  TINYINT      NOT NULL DEFAULT 0,
    female_instructors BOOLEAN NOT NULL DEFAULT FALSE,
    phone         VARCHAR(20)  NOT NULL,
    monogram      VARCHAR(3)   NOT NULL,
    hue           SMALLINT     NOT NULL DEFAULT 45,
    plan_id       BINARY(16)   NOT NULL,
    applied_at    DATETIME(6)  NULL,
    approved_at   DATETIME(6)  NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_school_slug (slug),
    UNIQUE KEY uk_school_dmt_reg (dmt_reg),
    KEY ix_school_status_town (status, town),
    CONSTRAINT fk_school_plan FOREIGN KEY (plan_id) REFERENCES plan (id), -- cross-module
    CONSTRAINT ck_school_status CHECK (status IN ('active', 'pending', 'suspended', 'rejected')),
    CONSTRAINT ck_school_pass_rate CHECK (pass_rate BETWEEN 0 AND 100),
    CONSTRAINT ck_school_rating CHECK (rating BETWEEN 0 AND 5)
);

CREATE TABLE school_language (
    school_id BINARY(16) NOT NULL,
    locale    VARCHAR(2) NOT NULL,
    PRIMARY KEY (school_id, locale),
    CONSTRAINT fk_school_language_school FOREIGN KEY (school_id) REFERENCES school (id) ON DELETE CASCADE,
    CONSTRAINT ck_school_language CHECK (locale IN ('en', 'si', 'ta'))
);

CREATE TABLE school_class (
    school_id BINARY(16) NOT NULL,
    cls       VARCHAR(3) NOT NULL,
    PRIMARY KEY (school_id, cls),
    KEY ix_school_class_cls (cls),
    CONSTRAINT fk_school_class_school FOREIGN KEY (school_id) REFERENCES school (id) ON DELETE CASCADE,
    CONSTRAINT ck_school_class CHECK (cls IN ('A', 'B', 'B1', 'C'))
);

CREATE TABLE school_photo (
    school_id BINARY(16)  NOT NULL,
    sort      TINYINT     NOT NULL,
    photo_key VARCHAR(60) NOT NULL COMMENT 'key into the frontend photo library (src/lib/media.ts) or a stored file id',
    PRIMARY KEY (school_id, sort),
    CONSTRAINT fk_school_photo_school FOREIGN KEY (school_id) REFERENCES school (id) ON DELETE CASCADE
);

CREATE TABLE branch (
    id          BINARY(16)    NOT NULL,
    school_id   BINARY(16)    NOT NULL,
    name        VARCHAR(120)  NOT NULL,
    address     VARCHAR(200)  NOT NULL,
    town        VARCHAR(80)   NOT NULL,
    lat         DECIMAL(9,6)  NOT NULL,
    lon         DECIMAL(9,6)  NOT NULL,
    hours       VARCHAR(120)  NOT NULL DEFAULT '',
    created_at  DATETIME(6)   NOT NULL,
    updated_at  DATETIME(6)   NOT NULL,
    version     BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_branch_school (school_id),
    KEY ix_branch_town (town),
    CONSTRAINT fk_branch_school FOREIGN KEY (school_id) REFERENCES school (id)
);

-- One row per school. Replaces the UI's hard-coded CUTOFF_H = 12, 30 % deposit and the
-- 25k / 30k / 40k balance limits with a single per-school value.
CREATE TABLE school_settings (
    school_id               BINARY(16)    NOT NULL,
    cancel_cutoff_hours     TINYINT       NOT NULL DEFAULT 12,
    deposit_percent         TINYINT       NOT NULL DEFAULT 30,
    deposit_round_to        DECIMAL(12,2) NOT NULL DEFAULT 500,
    booking_balance_limit   DECIMAL(12,2) NOT NULL DEFAULT 25000 COMMENT 'unpaid balance above this blocks new lessons',
    lesson_minutes          SMALLINT      NOT NULL DEFAULT 60,
    closed_weekdays         VARCHAR(20)   NOT NULL DEFAULT '7' COMMENT 'ISO weekdays, comma separated; 7 = Sunday',
    max_instalments         TINYINT       NOT NULL DEFAULT 3,
    created_at              DATETIME(6)   NOT NULL,
    updated_at              DATETIME(6)   NOT NULL,
    version                 BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (school_id),
    CONSTRAINT fk_school_settings_school FOREIGN KEY (school_id) REFERENCES school (id) ON DELETE CASCADE,
    CONSTRAINT ck_school_settings_cutoff CHECK (cancel_cutoff_hours BETWEEN 0 AND 72),
    CONSTRAINT ck_school_settings_deposit CHECK (deposit_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_school_settings_lesson CHECK (lesson_minutes BETWEEN 15 AND 240)
);

CREATE TABLE staff_member (
    id            BINARY(16)   NOT NULL,
    school_id     BINARY(16)   NOT NULL,
    user_id       BINARY(16)   NULL COMMENT 'NULL until the invite is accepted',
    display_name  VARCHAR(120) NOT NULL,
    phone         VARCHAR(16)  NULL,
    role          VARCHAR(20)  NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_staff_member_school (school_id),
    UNIQUE KEY uk_staff_member_user (school_id, user_id),
    CONSTRAINT fk_staff_member_school FOREIGN KEY (school_id) REFERENCES school (id),
    CONSTRAINT fk_staff_member_user FOREIGN KEY (user_id) REFERENCES user_account (id), -- cross-module
    CONSTRAINT ck_staff_member_role CHECK (role IN ('owner', 'front_desk', 'accountant', 'instructor'))
);
