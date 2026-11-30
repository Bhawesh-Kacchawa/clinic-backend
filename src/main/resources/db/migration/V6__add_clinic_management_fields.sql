ALTER TABLE clinic
    ADD COLUMN logo_url VARCHAR(1000),
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN plan VARCHAR(50) NOT NULL DEFAULT 'FREE',
    ADD COLUMN plan_expiry_date DATE,
    ADD COLUMN messaging_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN morning_start TIME NOT NULL DEFAULT '09:00',
    ADD COLUMN morning_end TIME NOT NULL DEFAULT '13:00',
    ADD COLUMN evening_start TIME NOT NULL DEFAULT '17:00',
    ADD COLUMN evening_end TIME NOT NULL DEFAULT '21:00',
    ADD COLUMN max_per_shift INTEGER NOT NULL DEFAULT 20,
    ADD COLUMN avg_minutes_per_patient INTEGER NOT NULL DEFAULT 15,
    ADD COLUMN booking_open_time TIME NOT NULL DEFAULT '00:00',
    ADD COLUMN booking_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD CONSTRAINT ck_clinic_status CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    ADD CONSTRAINT ck_clinic_morning_time CHECK (morning_start < morning_end),
    ADD CONSTRAINT ck_clinic_evening_time CHECK (evening_start < evening_end),
    ADD CONSTRAINT ck_clinic_max_per_shift CHECK (max_per_shift > 0),
    ADD CONSTRAINT ck_clinic_avg_minutes CHECK (avg_minutes_per_patient > 0);

ALTER TABLE staff_user
    ALTER COLUMN clinic_id DROP NOT NULL,
    DROP CONSTRAINT staff_user_role_check,
    ADD CONSTRAINT ck_staff_user_role CHECK (role IN ('DOCTOR', 'RECEPTIONIST', 'SUPER_ADMIN')),
    ADD CONSTRAINT ck_staff_user_clinic_role CHECK (
        (role = 'SUPER_ADMIN' AND clinic_id IS NULL)
        OR (role <> 'SUPER_ADMIN' AND clinic_id IS NOT NULL)
    );
