-- identity: people who can sign in, and how they prove it.

CREATE TABLE user_account (
    id             BINARY(16)   NOT NULL,
    phone          VARCHAR(16)  NULL COMMENT 'E.164, e.g. +94771234567',
    email          VARCHAR(254) NULL,
    password_hash  VARCHAR(100) NULL COMMENT 'platform admins only; others sign in by OTP',
    totp_secret    VARBINARY(64) NULL,
    display_name   VARCHAR(120) NOT NULL,
    locale         VARCHAR(2)   NOT NULL DEFAULT 'si',
    status         VARCHAR(20)  NOT NULL DEFAULT 'active',
    last_login_at  DATETIME(6)  NULL,
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NOT NULL,
    version        BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_account_phone (phone),
    UNIQUE KEY uk_user_account_email (email),
    CONSTRAINT ck_user_account_locale CHECK (locale IN ('en', 'si', 'ta')),
    CONSTRAINT ck_user_account_status CHECK (status IN ('active', 'disabled')),
    CONSTRAINT ck_user_account_login CHECK (phone IS NOT NULL OR email IS NOT NULL)
);

CREATE TABLE otp_challenge (
    id            BINARY(16)  NOT NULL,
    phone         VARCHAR(16) NOT NULL,
    purpose       VARCHAR(20) NOT NULL,
    code_hash     VARCHAR(100) NOT NULL,
    attempts      TINYINT     NOT NULL DEFAULT 0,
    expires_at    DATETIME(6) NOT NULL,
    consumed_at   DATETIME(6) NULL,
    requested_ip  VARCHAR(45) NULL,
    created_at    DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_otp_challenge_phone (phone, created_at),
    CONSTRAINT ck_otp_challenge_purpose CHECK (purpose IN ('login', 'enrol', 'claim'))
);

CREATE TABLE refresh_token (
    id           BINARY(16)  NOT NULL,
    user_id      BINARY(16)  NOT NULL,
    token_hash   CHAR(64)    NOT NULL COMMENT 'SHA-256 hex of the opaque token',
    family_id    BINARY(16)  NOT NULL COMMENT 'rotation family; reuse of a rotated token revokes the family',
    device       VARCHAR(120) NULL,
    expires_at   DATETIME(6) NOT NULL,
    revoked_at   DATETIME(6) NULL,
    created_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_token_hash (token_hash),
    KEY ix_refresh_token_user (user_id),
    CONSTRAINT fk_refresh_token_user FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE CASCADE
);
