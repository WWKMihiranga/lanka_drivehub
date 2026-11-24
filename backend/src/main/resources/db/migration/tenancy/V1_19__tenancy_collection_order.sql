-- tenancy: the UI lists a school's languages and vehicle classes in the order the school chose
-- (e.g. "Sinhala · English · Tamil"), so the join tables keep a position.

ALTER TABLE school_language ADD COLUMN sort INT NOT NULL DEFAULT 0;
ALTER TABLE school_class    ADD COLUMN sort INT NOT NULL DEFAULT 0;
