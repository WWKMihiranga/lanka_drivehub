-- learners: a student is a platform-level person (one profile across every school they join).
-- Schools reach a student only through an enrolment, and see PII only while consent is granted.

CREATE TABLE student (
    id            BINARY(16)    NOT NULL,
    user_id       BINARY(16)    NULL COMMENT 'NULL for a walk-in who has not claimed the account yet',
    name          VARCHAR(120)  NOT NULL,
    nic_encrypted VARBINARY(128) NULL COMMENT 'AES-GCM ciphertext; key outside the DB',
    nic_hash      CHAR(64)      NULL COMMENT 'HMAC-SHA256 of the normalised NIC, for duplicate checks',
    nic_masked    VARCHAR(20)   NULL COMMENT 'display form, e.g. 2004123••••5',
    dob           DATE          NOT NULL,
    phone         VARCHAR(16)   NOT NULL COMMENT 'E.164',
    email         VARCHAR(254)  NULL,
    language      VARCHAR(2)    NOT NULL DEFAULT 'si',
    gender        VARCHAR(6)    NOT NULL,
    town          VARCHAR(80)   NOT NULL DEFAULT '',
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,
    version       BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_student_phone (phone),
    UNIQUE KEY uk_student_nic (nic_hash),
    UNIQUE KEY uk_student_user (user_id),
    CONSTRAINT fk_student_user FOREIGN KEY (user_id) REFERENCES user_account (id), -- cross-module
    CONSTRAINT ck_student_language CHECK (language IN ('en', 'si', 'ta')),
    CONSTRAINT ck_student_gender CHECK (gender IN ('female', 'male'))
);

-- Required for students under 18; gets read-only access once user_id is set.
CREATE TABLE guardian (
    student_id  BINARY(16)   NOT NULL,
    name        VARCHAR(120) NOT NULL,
    phone       VARCHAR(16)  NOT NULL,
    relation    VARCHAR(30)  NOT NULL,
    user_id     BINARY(16)   NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    version     BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (student_id),
    CONSTRAINT fk_guardian_student FOREIGN KEY (student_id) REFERENCES student (id) ON DELETE CASCADE,
    CONSTRAINT fk_guardian_user FOREIGN KEY (user_id) REFERENCES user_account (id) -- cross-module
);

-- Profile page "Shared with schools" toggles. Current state = latest row per (student, school).
CREATE TABLE consent (
    id            BINARY(16)  NOT NULL,
    student_id    BINARY(16)  NOT NULL,
    school_id     BINARY(16)  NOT NULL,
    granted_at    DATETIME(6) NOT NULL,
    withdrawn_at  DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY ix_consent_lookup (student_id, school_id, granted_at),
    CONSTRAINT fk_consent_student FOREIGN KEY (student_id) REFERENCES student (id) ON DELETE CASCADE,
    CONSTRAINT fk_consent_school FOREIGN KEY (school_id) REFERENCES school (id) -- cross-module
);

-- PDPA requests: "Download my data" and "Delete my account".
CREATE TABLE data_request (
    id            BINARY(16)   NOT NULL,
    student_id    BINARY(16)   NOT NULL,
    request_type  VARCHAR(10)  NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'received',
    result_ref    VARCHAR(200) NULL,
    requested_at  DATETIME(6)  NOT NULL,
    completed_at  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    KEY ix_data_request_student (student_id),
    CONSTRAINT fk_data_request_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT ck_data_request_type CHECK (request_type IN ('export', 'delete')),
    CONSTRAINT ck_data_request_status CHECK (status IN ('received', 'processing', 'completed', 'rejected'))
);
