-- shared: request idempotency (offline instructor sync, payment retries) and the
-- Spring Modulith event publication registry (transactional outbox between modules).

CREATE TABLE idempotency_key (
    idem_key         VARCHAR(80)  NOT NULL,
    user_id          BINARY(16)   NOT NULL,
    request_hash     CHAR(64)     NOT NULL,
    response_status  SMALLINT     NULL,
    response_body    MEDIUMTEXT   NULL,
    created_at       DATETIME(6)  NOT NULL,
    expires_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (user_id, idem_key),
    KEY ix_idempotency_key_expiry (expires_at)
);

-- Layout required by spring-modulith-events-jpa 2.1 (JpaEventPublication). Do not rename.
CREATE TABLE event_publication (
    id                      BINARY(16)    NOT NULL,
    listener_id             VARCHAR(512)  NOT NULL,
    event_type              VARCHAR(512)  NOT NULL,
    serialized_event        VARCHAR(4000) NOT NULL,
    publication_date        DATETIME(6)   NOT NULL,
    completion_date         DATETIME(6)   NULL,
    status                  VARCHAR(20)   NULL,
    completion_attempts     INT           NOT NULL DEFAULT 0,
    last_resubmission_date  DATETIME(6)   NULL,
    PRIMARY KEY (id),
    KEY ix_event_publication_completion (completion_date)
);

CREATE TABLE event_publication_archive (
    id                      BINARY(16)    NOT NULL,
    listener_id             VARCHAR(512)  NOT NULL,
    event_type              VARCHAR(512)  NOT NULL,
    serialized_event        VARCHAR(4000) NOT NULL,
    publication_date        DATETIME(6)   NOT NULL,
    completion_date         DATETIME(6)   NULL,
    status                  VARCHAR(20)   NULL,
    completion_attempts     INT           NOT NULL DEFAULT 0,
    last_resubmission_date  DATETIME(6)   NULL,
    PRIMARY KEY (id),
    KEY ix_event_publication_archive_completion (completion_date)
);
