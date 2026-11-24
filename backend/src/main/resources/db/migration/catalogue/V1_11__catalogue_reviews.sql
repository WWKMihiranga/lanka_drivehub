-- catalogue: reviews. "Reviews from enrolled students only": one per enrolment, enforced by FK + unique.

CREATE TABLE review (
    id            BINARY(16)  NOT NULL,
    school_id     BINARY(16)  NOT NULL,
    enrolment_id  BINARY(16)  NOT NULL,
    author        VARCHAR(60) NOT NULL COMMENT 'display form, e.g. Dilini F.',
    town          VARCHAR(80) NOT NULL DEFAULT '',
    rating        TINYINT     NOT NULL,
    body          TEXT        NOT NULL COMMENT 'API field: text',
    cls           VARCHAR(3)  NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'published',
    created_at    DATETIME(6) NOT NULL,
    updated_at    DATETIME(6) NOT NULL,
    version       BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_review_enrolment (enrolment_id),
    KEY ix_review_school (school_id, status, created_at),
    CONSTRAINT fk_review_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_review_enrolment FOREIGN KEY (enrolment_id) REFERENCES enrolment (id), -- cross-module
    CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_review_cls CHECK (cls IN ('A', 'B', 'B1', 'C')),
    CONSTRAINT ck_review_status CHECK (status IN ('published', 'hidden'))
);
