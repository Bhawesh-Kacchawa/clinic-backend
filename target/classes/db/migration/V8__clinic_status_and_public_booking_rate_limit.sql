ALTER TABLE clinic DROP CONSTRAINT ck_clinic_status;
ALTER TABLE clinic ADD CONSTRAINT ck_clinic_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'EXPIRED'));

CREATE TABLE public_booking_rate_limit (
    client_ip VARCHAR(64) PRIMARY KEY,
    request_times TIMESTAMPTZ[] NOT NULL,
    last_request_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_public_booking_rate_limit_last_request ON public_booking_rate_limit (last_request_at);
