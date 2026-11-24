-- instructors: keep the instructor's own order of languages and classes (shown on school profiles).

ALTER TABLE instructor_language ADD COLUMN sort INT NOT NULL DEFAULT 0;
ALTER TABLE instructor_class    ADD COLUMN sort INT NOT NULL DEFAULT 0;
