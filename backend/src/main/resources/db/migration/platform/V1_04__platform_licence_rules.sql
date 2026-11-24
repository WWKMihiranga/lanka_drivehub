-- platform: the licence rule library (admin "Licence rules" page, frontend LICENCE_RULES).
-- Resolution: most specific row wins: (school + class) > school > class > platform default,
-- then the latest effective_from that is not in the future.

CREATE TABLE licence_rule (
    id              BINARY(16)    NOT NULL,
    rule_key        VARCHAR(40)   NOT NULL,
    rule_value      DECIMAL(12,2) NOT NULL,
    cls             VARCHAR(3)    NULL,
    school_id       BINARY(16)    NULL,
    effective_from  DATE          NOT NULL,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_licence_rule_lookup (rule_key, effective_from),
    CONSTRAINT fk_licence_rule_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT ck_licence_rule_key CHECK (rule_key IN (
        'medicalValidMonths', 'permitValidMonths', 'minWaitAfterPermitMonths', 'minAgeTrial',
        'minAgeWritten', 'writtenRetakeFee', 'maxWrittenAttempts', 'noviceMonthlyCap')),
    CONSTRAINT ck_licence_rule_cls CHECK (cls IS NULL OR cls IN ('A', 'B', 'B1', 'C'))
);
