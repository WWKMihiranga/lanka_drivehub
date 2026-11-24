-- catalogue: towns learners search by. Schools whose home town shares an `area` are shown as
-- "near" each other in search (the frontend demo grouped Nugegoda/Maharagama/Kottawa and
-- Kelaniya/Negombo/Kadawatha/Peliyagoda). Replace `area` with geo search when coverage grows.

CREATE TABLE town (
    name        VARCHAR(80) NOT NULL,
    district    VARCHAR(80) NOT NULL,
    area        VARCHAR(40) NOT NULL,
    searchable  BOOLEAN     NOT NULL DEFAULT TRUE COMMENT 'offered in the search drop-down',
    sort        SMALLINT    NOT NULL DEFAULT 0,
    PRIMARY KEY (name),
    KEY ix_town_area (area)
);

INSERT INTO town (name, district, area, searchable, sort) VALUES
    ('Nugegoda',   'Colombo',    'colombo-south', TRUE,  1),
    ('Maharagama', 'Colombo',    'colombo-south', TRUE,  2),
    ('Kottawa',    'Colombo',    'colombo-south', FALSE, 3),
    ('Kelaniya',   'Gampaha',    'gampaha',       TRUE,  4),
    ('Negombo',    'Gampaha',    'gampaha',       TRUE,  5),
    ('Kadawatha',  'Gampaha',    'gampaha',       FALSE, 6),
    ('Peliyagoda', 'Gampaha',    'gampaha',       FALSE, 7),
    ('Kandy',      'Kandy',      'kandy',         TRUE,  8),
    ('Kurunegala', 'Kurunegala', 'kurunegala',    TRUE,  9),
    ('Galle',      'Galle',      'galle',         TRUE, 10);
