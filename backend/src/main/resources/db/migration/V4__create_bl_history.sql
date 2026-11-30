CREATE TABLE processed_bls (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    bl_number VARCHAR(255),
    CONSTRAINT processed_bls_number_not_blank CHECK (bl_number IS NULL OR CHAR_LENGTH(TRIM(bl_number)) > 0)
);

CREATE TABLE validation_attempts (
    id UUID PRIMARY KEY,
    bl_id UUID NOT NULL REFERENCES processed_bls(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(16) NOT NULL,
    CONSTRAINT validation_attempts_status_valid CHECK (status IN ('VALIDATED', 'REJECTED', 'ERROR'))
);

CREATE TABLE field_results (
    id UUID PRIMARY KEY,
    attempt_id UUID NOT NULL REFERENCES validation_attempts(id),
    section VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    expected_value TEXT NOT NULL,
    found_value TEXT,
    result VARCHAR(16) NOT NULL,
    CONSTRAINT field_results_section_valid CHECK (section IN ('CONSIGNEE', 'DESCRIPTION_OF_GOODS')),
    CONSTRAINT field_results_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT field_results_result_valid CHECK (result IN ('MATCH', 'MISMATCH', 'MISSING'))
);

CREATE INDEX validation_attempts_bl_id_idx ON validation_attempts(bl_id);
CREATE INDEX field_results_attempt_id_idx ON field_results(attempt_id);
