-- notification-service owns this database ("notifications"). The core never reads it.
-- One row per sms.requested message: the idempotency record and the delivery log in one.

CREATE TABLE sms_message (
    message_id    CHAR(36)      NOT NULL COMMENT 'from the core (= its notification_outbox.id); duplicates are ignored',
    phone         VARCHAR(16)   NOT NULL,
    text          VARCHAR(1000) NOT NULL,
    template      VARCHAR(60)   NULL,
    locale        VARCHAR(2)    NULL,
    kind          VARCHAR(14)   NULL,
    school_id     CHAR(36)      NULL,
    requested_at  DATETIME(6)   NULL COMMENT 'when the core queued it',
    received_at   DATETIME(6)   NOT NULL COMMENT 'when this service got it',
    status        VARCHAR(10)   NOT NULL,
    attempts      TINYINT       NOT NULL DEFAULT 0,
    last_error    VARCHAR(500)  NULL,
    send_after    DATETIME(6)   NOT NULL,
    sent_at       DATETIME(6)   NULL,
    PRIMARY KEY (message_id),
    KEY ix_sms_message_due (status, send_after),
    KEY ix_sms_message_phone (phone, received_at),
    CONSTRAINT ck_sms_message_status CHECK (status IN ('queued', 'sent', 'failed'))
);
