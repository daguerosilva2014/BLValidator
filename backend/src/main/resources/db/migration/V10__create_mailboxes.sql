-- Casillas IMAP de cada empresa. La contraseña se guarda cifrada (AES-GCM) porque hay que poder
-- usarla para conectarse; nunca en texto plano.
CREATE TABLE mailboxes (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    name VARCHAR(255) NOT NULL,
    host VARCHAR(255) NOT NULL,
    port INTEGER NOT NULL,
    username VARCHAR(255) NOT NULL,
    password_encrypted TEXT NOT NULL,
    folder VARCHAR(255) NOT NULL,
    -- Solo se procesarán correos recibidos después de esta fecha (E4b).
    connected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT mailboxes_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT mailboxes_host_not_blank CHECK (CHAR_LENGTH(TRIM(host)) > 0),
    CONSTRAINT mailboxes_username_not_blank CHECK (CHAR_LENGTH(TRIM(username)) > 0),
    CONSTRAINT mailboxes_folder_not_blank CHECK (CHAR_LENGTH(TRIM(folder)) > 0),
    CONSTRAINT mailboxes_port_range CHECK (port BETWEEN 1 AND 65535)
);

-- La misma casilla (servidor, usuario y carpeta) no se registra dos veces en una empresa.
CREATE UNIQUE INDEX mailboxes_client_account_unique
    ON mailboxes (client_id, LOWER(host), LOWER(username), folder);
