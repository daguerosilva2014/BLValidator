-- Adjuntos PDF ya ingresados desde una casilla. Se guarda en la misma transacción que el BL: si existe la
-- fila, existe el BL, y el adjunto no se vuelve a procesar aunque el correo siga sin leer.
CREATE TABLE ingested_attachments (
    id UUID PRIMARY KEY,
    -- Si se borra la casilla, el registro queda para saber de dónde vino el BL.
    mailbox_id UUID REFERENCES mailboxes(id) ON DELETE SET NULL,
    client_id UUID NOT NULL REFERENCES clients(id),
    bl_id UUID NOT NULL REFERENCES processed_bls(id),
    -- Message-ID del correo, o "uid:<uidvalidity>:<uid>" si no lo tiene.
    message_key VARCHAR(998) NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    sender VARCHAR(320),
    subject VARCHAR(998),
    file_name VARCHAR(255),
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ingested_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ingested_attachments_unique UNIQUE (mailbox_id, message_key, sha256)
);

CREATE INDEX ingested_attachments_bl_idx ON ingested_attachments(bl_id);

-- Estado del último sondeo, para que una casilla con la contraseña vencida no falle en silencio.
ALTER TABLE mailboxes ADD COLUMN last_checked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE mailboxes ADD COLUMN last_error VARCHAR(500);
