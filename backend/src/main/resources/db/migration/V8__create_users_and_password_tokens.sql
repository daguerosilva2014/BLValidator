CREATE TABLE users (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    email VARCHAR(320) NOT NULL,
    -- Nulo mientras la persona no aceptó su invitación.
    password_hash VARCHAR(100),
    role VARCHAR(16) NOT NULL,
    -- Se incrementa para invalidar todos los JWT emitidos antes.
    session_version INTEGER NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT users_email_unique UNIQUE (email),
    CONSTRAINT users_email_lowercase CHECK (email = LOWER(email)),
    CONSTRAINT users_role_valid CHECK (role IN ('ADMIN', 'USER'))
);

CREATE INDEX users_client_id_idx ON users(client_id);

CREATE TABLE password_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    purpose VARCHAR(16) NOT NULL,
    -- Solo se guarda el hash SHA-256: quien lea la base no puede usar los enlaces.
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT password_tokens_hash_unique UNIQUE (token_hash),
    CONSTRAINT password_tokens_purpose_valid CHECK (purpose IN ('RESET', 'INVITATION'))
);

CREATE INDEX password_tokens_user_id_idx ON password_tokens(user_id);
