-- enrolment: "Instructor preference" from the enrolment form (female instructor / any).
-- Used when the school assigns an instructor ("Schools try to match where possible").

ALTER TABLE enrolment
    ADD COLUMN instructor_preference VARCHAR(6) NOT NULL DEFAULT 'any' AFTER branch_id,
    ADD CONSTRAINT ck_enrolment_instructor_preference CHECK (instructor_preference IN ('female', 'any'));
