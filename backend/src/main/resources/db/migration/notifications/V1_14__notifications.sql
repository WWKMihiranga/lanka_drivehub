-- notifications: queued SMS / push (sent by a worker), in-app notices and per-user preferences.

CREATE TABLE notification_outbox (
    id             BINARY(16)   NOT NULL,
    user_id        BINARY(16)   NULL,
    phone          VARCHAR(16)  NULL,
    channel        VARCHAR(10)  NOT NULL,
    template_key   VARCHAR(60)  NOT NULL COMMENT 'e.g. lesson.booked, payment.receipt',
    locale         VARCHAR(2)   NOT NULL,
    params         JSON         NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'queued',
    attempts       TINYINT      NOT NULL DEFAULT 0,
    last_error     VARCHAR(500) NULL,
    send_after     DATETIME(6)  NOT NULL,
    sent_at        DATETIME(6)  NULL,
    dedupe_key     VARCHAR(120) NULL COMMENT 'stops the same reminder going twice',
    school_id      BINARY(16)   NULL COMMENT 'for per-plan SMS quotas',
    created_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_outbox_dedupe (dedupe_key),
    KEY ix_notification_outbox_due (status, send_after),
    KEY ix_notification_outbox_school (school_id, created_at),
    CONSTRAINT ck_notification_outbox_channel CHECK (channel IN ('sms', 'whatsapp', 'push')),
    CONSTRAINT ck_notification_outbox_status CHECK (status IN ('queued', 'sent', 'failed', 'skipped')),
    CONSTRAINT ck_notification_outbox_locale CHECK (locale IN ('en', 'si', 'ta'))
);

CREATE TABLE notice (
    id          BINARY(16)   NOT NULL,
    audience    VARCHAR(10)  NOT NULL,
    owner_id    BINARY(16)   NOT NULL COMMENT 'student id or school id, by audience',
    tone        VARCHAR(10)  NOT NULL DEFAULT 'info',
    title       VARCHAR(160) NOT NULL,
    body        VARCHAR(1000) NOT NULL,
    read_at     DATETIME(6)  NULL,
    created_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY ix_notice_owner (audience, owner_id, created_at),
    CONSTRAINT ck_notice_audience CHECK (audience IN ('student', 'school')),
    CONSTRAINT ck_notice_tone CHECK (tone IN ('info', 'warning', 'success', 'error'))
);

CREATE TABLE notification_pref (
    user_id     BINARY(16)  NOT NULL,
    channel     VARCHAR(10) NOT NULL,
    enabled     BOOLEAN     NOT NULL,
    updated_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id, channel),
    CONSTRAINT fk_notification_pref_user FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE CASCADE, -- cross-module
    CONSTRAINT ck_notification_pref_channel CHECK (channel IN ('sms', 'whatsapp', 'push'))
);
