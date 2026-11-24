-- learners: the enrolment form asks for an *instructor* preference, not the learner's gender,
-- and the walk-in form asks neither. Gender becomes optional; the preference moves to enrolment.

ALTER TABLE student MODIFY COLUMN gender VARCHAR(6) NULL;
