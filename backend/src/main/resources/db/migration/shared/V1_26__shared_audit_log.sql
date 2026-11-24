-- shared: who changed what. Written by lk.drivehub.shared.audit.AuditTrail in the same transaction
-- as the change, so a rolled-back change leaves no audit row. Rows are never updated or deleted.

CREATE TABLE audit_log (
    id           BINARY(16)    NOT NULL,
    at           DATETIME(6)   NOT NULL,
    actor_id     BINARY(16)    NULL COMMENT 'user_account id; NULL for system jobs',
    actor_name   VARCHAR(120)  NULL,
    school_id    BINARY(16)    NULL,
    action       VARCHAR(60)   NOT NULL COMMENT 'e.g. school.status, plan.update, consent.withdraw',
    target_type  VARCHAR(30)   NOT NULL,
    target_id    VARCHAR(64)   NULL,
    details      JSON          NULL,
    request_id   VARCHAR(64)   NULL,
    PRIMARY KEY (id),
    KEY ix_audit_log_at (at),
    KEY ix_audit_log_school (school_id, at),
    KEY ix_audit_log_target (target_type, target_id)
);
