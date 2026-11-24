-- notifications: what kind of message each outbox row is, so the dispatcher can apply the rules:
--   transactional  sign-in codes, receipts, booking changes: always sent, never counted against a quota
--   reminder       automatic lesson / deadline / overdue reminders: respect the student's SMS
--                  preference and the school's monthly SMS allowance (plan.sms_per_month)
--   school         sent by school staff ("Send SMS", "Remind overdue"): counted against the allowance
--   staff          alerts to school staff (document and licence expiry): counted, never blocked

ALTER TABLE notification_outbox
    ADD COLUMN kind VARCHAR(14) NOT NULL DEFAULT 'transactional' AFTER channel,
    ADD CONSTRAINT ck_notification_outbox_kind CHECK (kind IN ('transactional', 'reminder', 'school', 'staff'));
