-- platform: subscription plans and "Book a demo" leads.

CREATE TABLE plan (
    id             BINARY(16)    NOT NULL,
    code           VARCHAR(20)   NOT NULL,
    name           VARCHAR(60)   NOT NULL,
    price          DECIMAL(12,2) NOT NULL COMMENT 'LKR per month',
    max_students   INT           NULL COMMENT 'NULL = unlimited',
    sms_per_month  INT           NOT NULL,
    max_branches   INT           NULL COMMENT 'NULL = unlimited',
    created_at     DATETIME(6)   NOT NULL,
    updated_at     DATETIME(6)   NOT NULL,
    version        BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_code (code),
    CONSTRAINT ck_plan_code CHECK (code IN ('starter', 'growth', 'multi'))
);

CREATE TABLE sales_lead (
    id          BINARY(16)   NOT NULL,
    name        VARCHAR(120) NOT NULL,
    school      VARCHAR(160) NOT NULL,
    phone       VARCHAR(16)  NOT NULL,
    town        VARCHAR(80)  NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'new',
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    version     BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_sales_lead_created (created_at),
    CONSTRAINT ck_sales_lead_status CHECK (status IN ('new', 'contacted', 'converted', 'closed'))
);
