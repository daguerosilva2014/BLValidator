ALTER TABLE validation_attempts ADD COLUMN error_reason VARCHAR(32);

ALTER TABLE validation_attempts ADD CONSTRAINT validation_attempts_error_reason_valid
    CHECK (error_reason IS NULL OR error_reason IN ('CARRIER_NOT_FOUND', 'NO_EVALUABLE_FIELDS'));

ALTER TABLE validation_attempts ADD CONSTRAINT validation_attempts_error_reason_status
    CHECK (error_reason IS NULL OR status = 'ERROR');
