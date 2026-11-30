CREATE TABLE templates (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    name VARCHAR(255) NOT NULL,
    CONSTRAINT templates_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0)
);

CREATE TABLE template_fields (
    id UUID PRIMARY KEY,
    template_id UUID NOT NULL REFERENCES templates(id),
    section VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    expected_value TEXT,
    CONSTRAINT template_fields_section_valid CHECK (section IN ('CONSIGNEE', 'DESCRIPTION_OF_GOODS')),
    CONSTRAINT template_fields_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0)
);
