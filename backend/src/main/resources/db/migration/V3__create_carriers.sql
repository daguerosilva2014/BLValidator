ALTER TABLE templates ADD CONSTRAINT templates_id_client_unique UNIQUE (id, client_id);

CREATE TABLE carriers (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    template_id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    prefix VARCHAR(255) NOT NULL,
    CONSTRAINT carriers_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT carriers_prefix_not_blank CHECK (CHAR_LENGTH(TRIM(prefix)) > 0),
    CONSTRAINT carriers_prefix_unique UNIQUE (client_id, prefix),
    CONSTRAINT carriers_template_same_client FOREIGN KEY (template_id, client_id)
        REFERENCES templates(id, client_id)
);
