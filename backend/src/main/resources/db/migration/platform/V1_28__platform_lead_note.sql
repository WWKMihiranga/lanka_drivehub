-- platform: the admin's follow-up on a "Book a demo" lead (status already exists).

ALTER TABLE sales_lead
    ADD COLUMN note VARCHAR(500) NULL COMMENT 'admin follow-up note' AFTER status;
