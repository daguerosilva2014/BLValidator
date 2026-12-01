ALTER TABLE validation_attempts DROP CONSTRAINT validation_attempts_error_reason_valid;

ALTER TABLE validation_attempts ADD CONSTRAINT validation_attempts_error_reason_valid
    CHECK (error_reason IS NULL OR error_reason IN (
        'CARRIER_NOT_FOUND', 'NO_EVALUABLE_FIELDS', 'BL_NUMBER_NOT_FOUND', 'DOCUMENT_UNREADABLE',
        'READING_SERVICE_FAILED'
    ));
