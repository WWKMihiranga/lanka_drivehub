-- learners: the walk-in form treats date of birth as optional (the demo filled in a fake
-- 2004-01-01). Store "unknown" instead of an invented date; online enrolment still requires it.

ALTER TABLE student MODIFY COLUMN dob DATE NULL;
