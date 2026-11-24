-- learners: account deletion. A deletion request waits out a grace period (due_at), then the
-- student's personal details are erased (anonymised_at). Enrolments and payments stay, because
-- schools must keep them by law; they then point at an anonymous student.

ALTER TABLE data_request
    ADD COLUMN due_at DATETIME(6) NULL COMMENT 'deletion: when the job may erase the account' AFTER requested_at;

ALTER TABLE student
    ADD COLUMN anonymised_at DATETIME(6) NULL AFTER town;
