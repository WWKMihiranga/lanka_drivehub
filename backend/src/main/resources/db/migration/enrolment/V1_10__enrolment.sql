-- enrolment: a student's course at one school, and their licence journey
-- medical -> written -> permit -> training -> trial -> licensed.

CREATE TABLE enrolment (
    id                BINARY(16)    NOT NULL,
    student_id        BINARY(16)    NOT NULL,
    school_id         BINARY(16)    NOT NULL,
    package_id        BINARY(16)    NOT NULL,
    instructor_id     BINARY(16)    NOT NULL,
    branch_id         BINARY(16)    NOT NULL,
    status            VARCHAR(20)   NOT NULL DEFAULT 'active',
    stage             VARCHAR(20)   NOT NULL DEFAULT 'medical',
    channel           VARCHAR(10)   NOT NULL COMMENT 'online = marketplace, desk = walk-in',
    medical_date      DATE          NOT NULL,
    written_date      DATE          NULL,
    written_result    VARCHAR(4)    NULL,
    written_attempts  TINYINT       NOT NULL DEFAULT 0,
    permit_date       DATE          NULL,
    trial_date        DATE          NULL,
    trial_attempts    TINYINT       NOT NULL DEFAULT 0,
    licensed_date     DATE          NULL,
    total             DECIMAL(12,2) NOT NULL COMMENT 'package price at enrolment time',
    paid              DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT 'maintained with payments in one transaction',
    lessons_total     SMALLINT      NOT NULL,
    notes             TEXT          NULL,
    created_at        DATETIME(6)   NOT NULL,
    updated_at        DATETIME(6)   NOT NULL,
    version           BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_enrolment_school_stage (school_id, stage),
    KEY ix_enrolment_school_created (school_id, created_at) COMMENT 'monthly novice intake count',
    KEY ix_enrolment_student (student_id),
    KEY ix_enrolment_instructor (instructor_id, status),
    CONSTRAINT fk_enrolment_student FOREIGN KEY (student_id) REFERENCES student (id), -- cross-module
    CONSTRAINT fk_enrolment_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_enrolment_package FOREIGN KEY (package_id) REFERENCES training_package (id), -- cross-module
    CONSTRAINT fk_enrolment_instructor FOREIGN KEY (instructor_id) REFERENCES instructor (id), -- cross-module
    CONSTRAINT fk_enrolment_branch FOREIGN KEY (branch_id) REFERENCES branch (id), -- cross-module
    CONSTRAINT ck_enrolment_status CHECK (status IN ('pending', 'active', 'completed', 'cancelled')),
    CONSTRAINT ck_enrolment_stage CHECK (stage IN ('medical', 'written', 'permit', 'training', 'trial', 'licensed')),
    CONSTRAINT ck_enrolment_channel CHECK (channel IN ('online', 'desk')),
    CONSTRAINT ck_enrolment_written_result CHECK (written_result IS NULL OR written_result IN ('pass', 'fail')),
    CONSTRAINT ck_enrolment_money CHECK (total >= 0 AND paid >= 0 AND paid <= total)
);

-- Current score per skill (0-5). Keys match the frontend SkillKey union.
CREATE TABLE enrolment_skill (
    enrolment_id  BINARY(16)  NOT NULL,
    skill_key     VARCHAR(20) NOT NULL,
    score         TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (enrolment_id, skill_key),
    CONSTRAINT fk_enrolment_skill FOREIGN KEY (enrolment_id) REFERENCES enrolment (id) ON DELETE CASCADE,
    CONSTRAINT ck_enrolment_skill_key CHECK (skill_key IN (
        'mirrors', 'movingOff', 'steering', 'reverseParking', 'lManoeuvre', 'roadRules', 'speed', 'junctions')),
    CONSTRAINT ck_enrolment_skill_score CHECK (score BETWEEN 0 AND 5)
);

-- Audit of every stage change (student file "Record medical done" ... "Record trial pass").
CREATE TABLE stage_transition (
    id            BINARY(16)  NOT NULL,
    enrolment_id  BINARY(16)  NOT NULL,
    from_stage    VARCHAR(20) NOT NULL,
    to_stage      VARCHAR(20) NOT NULL,
    payload       JSON        NULL COMMENT 'dates / results recorded with the change',
    by_user_id    BINARY(16)  NULL,
    transitioned_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_stage_transition_enrolment (enrolment_id, transitioned_at),
    CONSTRAINT fk_stage_transition_enrolment FOREIGN KEY (enrolment_id) REFERENCES enrolment (id) ON DELETE CASCADE
);
