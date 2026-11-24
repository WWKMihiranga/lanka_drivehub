-- billing: what is owed (instalment), what was received (payment) and how one pays the other
-- (payment_allocation). The UI's single Payment list is a read view over payment + open instalments.
-- "overdue" is derived (status = 'due' AND due_date < today in Asia/Colombo), not stored.

CREATE TABLE instalment (
    id            BINARY(16)    NOT NULL,
    enrolment_id  BINARY(16)    NOT NULL,
    school_id     BINARY(16)    NOT NULL,
    student_id    BINARY(16)    NOT NULL,
    label         VARCHAR(60)   NOT NULL COMMENT 'Deposit, Balance, Instalment 2 ...',
    amount        DECIMAL(12,2) NOT NULL,
    due_date      DATE          NOT NULL,
    status        VARCHAR(12)   NOT NULL DEFAULT 'due',
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,
    version       BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_instalment_enrolment (enrolment_id, status, due_date),
    KEY ix_instalment_school_due (school_id, status, due_date),
    CONSTRAINT fk_instalment_enrolment FOREIGN KEY (enrolment_id) REFERENCES enrolment (id), -- cross-module
    CONSTRAINT ck_instalment_status CHECK (status IN ('due', 'paid', 'cancelled')),
    CONSTRAINT ck_instalment_amount CHECK (amount > 0)
);

CREATE TABLE payment (
    id            BINARY(16)    NOT NULL,
    enrolment_id  BINARY(16)    NOT NULL,
    school_id     BINARY(16)    NOT NULL,
    student_id    BINARY(16)    NOT NULL,
    amount        DECIMAL(12,2) NOT NULL,
    method        VARCHAR(10)   NOT NULL,
    status        VARCHAR(10)   NOT NULL DEFAULT 'pending',
    ref           VARCHAR(40)   NOT NULL COMMENT 'receipt number shown to users, e.g. PH-482137',
    gateway_ref   VARCHAR(80)   NULL COMMENT 'PayHere payment_id',
    label         VARCHAR(60)   NOT NULL DEFAULT 'Payment',
    recorded_by   BINARY(16)    NULL COMMENT 'staff user for desk payments',
    paid_at       DATETIME(6)   NULL,
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,
    version       BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payment_ref (school_id, ref),
    UNIQUE KEY uk_payment_gateway_ref (gateway_ref),
    KEY ix_payment_enrolment (enrolment_id),
    KEY ix_payment_school_paid (school_id, status, paid_at),
    CONSTRAINT fk_payment_enrolment FOREIGN KEY (enrolment_id) REFERENCES enrolment (id), -- cross-module
    CONSTRAINT ck_payment_method CHECK (method IN ('card', 'lankaqr', 'ezcash', 'cash', 'bank')),
    CONSTRAINT ck_payment_status CHECK (status IN ('pending', 'paid', 'failed', 'refunded')),
    CONSTRAINT ck_payment_amount CHECK (amount > 0)
);

CREATE TABLE payment_allocation (
    payment_id     BINARY(16)    NOT NULL,
    instalment_id  BINARY(16)    NOT NULL,
    amount         DECIMAL(12,2) NOT NULL,
    PRIMARY KEY (payment_id, instalment_id),
    KEY ix_payment_allocation_instalment (instalment_id),
    CONSTRAINT fk_payment_allocation_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_payment_allocation_instalment FOREIGN KEY (instalment_id) REFERENCES instalment (id),
    CONSTRAINT ck_payment_allocation_amount CHECK (amount > 0)
);

-- Raw PayHere notify_url calls, kept for reconciliation and disputes.
CREATE TABLE gateway_notification (
    id            BINARY(16)  NOT NULL,
    provider      VARCHAR(20) NOT NULL DEFAULT 'payhere',
    order_id      VARCHAR(80) NULL,
    payload       JSON        NOT NULL,
    signature_ok  BOOLEAN     NOT NULL,
    processed_at  DATETIME(6) NULL,
    received_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_gateway_notification_order (order_id)
);
