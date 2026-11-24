-- catalogue: training packages a school sells (frontend type: Package).

CREATE TABLE training_package (
    id              BINARY(16)    NOT NULL,
    school_id       BINARY(16)    NOT NULL,
    cls             VARCHAR(3)    NOT NULL,
    name            VARCHAR(120)  NOT NULL,
    transmission    VARCHAR(6)    NOT NULL,
    lessons         SMALLINT      NOT NULL,
    theory_hours    SMALLINT      NOT NULL DEFAULT 0,
    duration_weeks  SMALLINT      NOT NULL,
    price           DECIMAL(12,2) NOT NULL,
    instalments     BOOLEAN       NOT NULL DEFAULT FALSE,
    trial_vehicle   BOOLEAN       NOT NULL DEFAULT TRUE,
    popular         BOOLEAN       NOT NULL DEFAULT FALSE,
    visible         BOOLEAN       NOT NULL DEFAULT TRUE COMMENT 'Packages page Hide/Show; hidden = no new online enrolments',
    sort            SMALLINT      NOT NULL DEFAULT 0,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_training_package_school (school_id, visible),
    KEY ix_training_package_cls_price (cls, price),
    CONSTRAINT fk_training_package_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT ck_training_package_cls CHECK (cls IN ('A', 'B', 'B1', 'C')),
    CONSTRAINT ck_training_package_transmission CHECK (transmission IN ('manual', 'auto')),
    CONSTRAINT ck_training_package_price CHECK (price >= 0),
    CONSTRAINT ck_training_package_lessons CHECK (lessons > 0)
);
