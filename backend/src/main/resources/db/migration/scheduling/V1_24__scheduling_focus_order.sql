-- scheduling: a lesson's focus skills are shown in the order they were set ("Mirrors, Road rules").

ALTER TABLE event_focus ADD COLUMN sort INT NOT NULL DEFAULT 0;
