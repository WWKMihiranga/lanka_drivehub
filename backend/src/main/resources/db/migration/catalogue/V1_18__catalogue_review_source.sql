-- catalogue: reviews carried over from before a school joined DriveHub have no enrolment here.
-- Reviews written on the platform must still come from an enrolment.

ALTER TABLE review
    ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'platform' AFTER enrolment_id,
    MODIFY COLUMN enrolment_id BINARY(16) NULL,
    ADD CONSTRAINT ck_review_source CHECK (source IN ('platform', 'imported')),
    ADD CONSTRAINT ck_review_source_enrolment CHECK (source <> 'platform' OR enrolment_id IS NOT NULL);
