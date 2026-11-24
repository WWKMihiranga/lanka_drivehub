-- Reference data needed in every environment (not demo data).
-- Plans: values from the admin Plans page / For Schools pricing.
-- Licence rules: platform defaults from the frontend's LICENCE_RULES.

INSERT INTO plan (id, code, name, price, max_students, sms_per_month, max_branches, created_at, updated_at) VALUES
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000001'), 'starter', 'Starter',       4900.00,   60,  300,    1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000002'), 'growth',  'Growth',        9900.00,  250, 1500,    2, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000003'), 'multi',   'Multi-branch', 19900.00, NULL, 6000, NULL, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));

INSERT INTO licence_rule (id, rule_key, rule_value, cls, school_id, effective_from, created_at, updated_at) VALUES
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000101'), 'medicalValidMonths',        6, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000102'), 'permitValidMonths',        18, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000103'), 'minWaitAfterPermitMonths',  3, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000104'), 'minAgeTrial',              18, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000105'), 'minAgeWritten',            17, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000106'), 'writtenRetakeFee',        100, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000107'), 'maxWrittenAttempts',        3, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (UUID_TO_BIN('0190f1a0-0000-7000-8000-000000000108'), 'noviceMonthlyCap',         40, NULL, NULL, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
