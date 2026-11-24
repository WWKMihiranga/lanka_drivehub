-- fleet: training vehicles and their legal documents.

CREATE TABLE vehicle (
    id            BINARY(16)  NOT NULL,
    school_id     BINARY(16)  NOT NULL,
    branch_id     BINARY(16)  NOT NULL,
    reg           VARCHAR(20) NOT NULL COMMENT 'registration plate, e.g. WP CAB-4521',
    model         VARCHAR(80) NOT NULL,
    cls           VARCHAR(3)  NOT NULL,
    transmission  VARCHAR(6)  NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'active',
    created_at    DATETIME(6) NOT NULL,
    updated_at    DATETIME(6) NOT NULL,
    version       BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vehicle_reg (school_id, reg),
    KEY ix_vehicle_school_cls (school_id, cls, transmission),
    CONSTRAINT fk_vehicle_school FOREIGN KEY (school_id) REFERENCES school (id), -- cross-module
    CONSTRAINT fk_vehicle_branch FOREIGN KEY (branch_id) REFERENCES branch (id), -- cross-module
    CONSTRAINT ck_vehicle_cls CHECK (cls IN ('A', 'B', 'B1', 'C')),
    CONSTRAINT ck_vehicle_transmission CHECK (transmission IN ('manual', 'auto')),
    CONSTRAINT ck_vehicle_status CHECK (status IN ('active', 'maintenance', 'retired'))
);

-- API flattens these into revenueExpiry / insuranceExpiry / emissionExpiry.
CREATE TABLE vehicle_document (
    vehicle_id  BINARY(16)   NOT NULL,
    doc_type    VARCHAR(20)  NOT NULL,
    expiry      DATE         NOT NULL,
    file_ref    VARCHAR(200) NULL COMMENT 'uploaded scan (later)',
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (vehicle_id, doc_type),
    KEY ix_vehicle_document_expiry (expiry),
    CONSTRAINT fk_vehicle_document_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id) ON DELETE CASCADE,
    CONSTRAINT ck_vehicle_document_type CHECK (doc_type IN ('revenue', 'insurance', 'emission'))
);
