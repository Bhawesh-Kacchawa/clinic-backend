ALTER TABLE clinic
    ADD COLUMN morning_max_per_shift INTEGER,
    ADD COLUMN evening_max_per_shift INTEGER;

UPDATE clinic
SET morning_max_per_shift = max_per_shift,
    evening_max_per_shift = max_per_shift;

ALTER TABLE clinic
    ALTER COLUMN morning_max_per_shift SET NOT NULL,
    ALTER COLUMN morning_max_per_shift SET DEFAULT 20,
    ALTER COLUMN evening_max_per_shift SET NOT NULL,
    ALTER COLUMN evening_max_per_shift SET DEFAULT 20,
    ADD CONSTRAINT ck_clinic_morning_max_per_shift CHECK (morning_max_per_shift > 0),
    ADD CONSTRAINT ck_clinic_evening_max_per_shift CHECK (evening_max_per_shift > 0);
