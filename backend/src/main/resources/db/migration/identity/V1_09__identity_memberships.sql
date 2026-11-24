-- identity: what a signed-in user may act as. Becomes the role claims in the access token.
-- school_id is NULL for STUDENT, GUARDIAN and PLATFORM_ADMIN.

CREATE TABLE membership (
    id             BINARY(16)  NOT NULL,
    user_id        BINARY(16)  NOT NULL,
    role           VARCHAR(20) NOT NULL,
    school_id      BINARY(16)  NULL,
    student_id     BINARY(16)  NULL,
    instructor_id  BINARY(16)  NULL,
    -- MySQL unique keys ignore NULLs, so uniqueness uses a non-null stand-in for "no school".
    school_key     BINARY(16)  AS (COALESCE(school_id, 0x00000000000000000000000000000000)) STORED,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_membership (user_id, role, school_key),
    KEY ix_membership_school (school_id, role),
    CONSTRAINT fk_membership_user FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_membership_student FOREIGN KEY (student_id) REFERENCES student (id), -- cross-module
    CONSTRAINT fk_membership_instructor FOREIGN KEY (instructor_id) REFERENCES instructor (id), -- cross-module
    CONSTRAINT ck_membership_role CHECK (role IN (
        'STUDENT', 'GUARDIAN', 'SCHOOL_OWNER', 'FRONT_DESK', 'ACCOUNTANT', 'INSTRUCTOR', 'PLATFORM_ADMIN')),
    CONSTRAINT ck_membership_scope CHECK (
        (role IN ('SCHOOL_OWNER', 'FRONT_DESK', 'ACCOUNTANT', 'INSTRUCTOR') AND school_id IS NOT NULL)
        OR (role IN ('STUDENT', 'GUARDIAN', 'PLATFORM_ADMIN') AND school_id IS NULL)),
    CONSTRAINT ck_membership_links CHECK (
        (role <> 'INSTRUCTOR' OR instructor_id IS NOT NULL)
        AND (role NOT IN ('STUDENT', 'GUARDIAN') OR student_id IS NOT NULL))
);
