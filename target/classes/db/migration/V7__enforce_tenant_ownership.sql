ALTER TABLE staff_user ADD CONSTRAINT uk_staff_user_id_clinic UNIQUE (id, clinic_id);
ALTER TABLE clinic_session ADD CONSTRAINT uk_clinic_session_id_clinic UNIQUE (id, clinic_id);

ALTER TABLE clinic_session
    ADD CONSTRAINT fk_session_doctor_clinic
    FOREIGN KEY (doctor_id, clinic_id) REFERENCES staff_user (id, clinic_id);

ALTER TABLE booking ADD COLUMN clinic_id UUID;
UPDATE booking
SET clinic_id = clinic_session.clinic_id
FROM clinic_session
WHERE booking.session_id = clinic_session.id;
ALTER TABLE booking
    ALTER COLUMN clinic_id SET NOT NULL,
    ADD CONSTRAINT fk_booking_clinic FOREIGN KEY (clinic_id) REFERENCES clinic (id),
    ADD CONSTRAINT fk_booking_session_clinic
        FOREIGN KEY (session_id, clinic_id) REFERENCES clinic_session (id, clinic_id);
CREATE INDEX idx_booking_clinic_id ON booking (clinic_id);

UPDATE audit_log
SET clinic_id = booking.clinic_id
FROM booking
WHERE audit_log.clinic_id IS NULL
  AND audit_log.entity_type = 'BOOKING'
  AND audit_log.entity_id = booking.id;

UPDATE audit_log
SET clinic_id = staff_user.clinic_id
FROM staff_user
WHERE audit_log.clinic_id IS NULL
  AND audit_log.actor_id = staff_user.id
  AND staff_user.clinic_id IS NOT NULL;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM audit_log
        JOIN booking ON audit_log.entity_type = 'BOOKING' AND audit_log.entity_id = booking.id
        WHERE audit_log.clinic_id IS DISTINCT FROM booking.clinic_id
    ) THEN
        RAISE EXCEPTION 'An audit entry belongs to a different clinic than its booking';
    END IF;
END
$$;

ALTER TABLE audit_log ALTER COLUMN clinic_id SET NOT NULL;
