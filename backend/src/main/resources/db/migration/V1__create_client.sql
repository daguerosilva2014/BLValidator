CREATE TABLE clients (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    CONSTRAINT clients_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0)
);
