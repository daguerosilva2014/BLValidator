-- SMTP de cada casilla, para responder al remitente desde la misma cuenta que recibió el BL (E6b).
-- Opcional: sin SMTP, la casilla solo lee. Usa las mismas credenciales cifradas que IMAP.
ALTER TABLE mailboxes ADD COLUMN smtp_host VARCHAR(255);
ALTER TABLE mailboxes ADD COLUMN smtp_port INTEGER;
ALTER TABLE mailboxes ADD CONSTRAINT mailboxes_smtp_complete CHECK ((smtp_host IS NULL) = (smtp_port IS NULL));
ALTER TABLE mailboxes ADD CONSTRAINT mailboxes_smtp_port_range CHECK (smtp_port BETWEEN 1 AND 65535);

-- Outbox de avisos al remitente: se guarda el pedido con el texto exacto y una tarea lo envía y reintenta.
CREATE TABLE sender_notices (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    bl_id UUID NOT NULL REFERENCES processed_bls(id),
    -- Un aviso por resultado: un doble clic o dos personas a la vez no generan dos correos.
    attempt_id UUID NOT NULL UNIQUE REFERENCES validation_attempts(id),
    -- Si se borra la casilla, el aviso queda registrado y el envío pendiente falla con un motivo claro.
    mailbox_id UUID REFERENCES mailboxes(id) ON DELETE SET NULL,
    kind VARCHAR(16) NOT NULL,
    recipient VARCHAR(320) NOT NULL,
    subject VARCHAR(998) NOT NULL,
    body TEXT NOT NULL,
    in_reply_to VARCHAR(998),
    status VARCHAR(16) NOT NULL,
    requested_by UUID NOT NULL REFERENCES users(id),
    requested_at TIMESTAMP WITH TIME ZONE NOT NULL,
    send_attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE,
    sent_at TIMESTAMP WITH TIME ZONE,
    last_error VARCHAR(500),
    CONSTRAINT sender_notices_kind_valid CHECK (kind IN ('CORRECTION', 'UNREADABLE')),
    CONSTRAINT sender_notices_status_valid CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT sender_notices_pending_has_schedule CHECK (status <> 'PENDING' OR next_attempt_at IS NOT NULL),
    CONSTRAINT sender_notices_sent_has_date CHECK (status <> 'SENT' OR sent_at IS NOT NULL)
);

CREATE INDEX sender_notices_bl_idx ON sender_notices(bl_id);
-- La tarea de envío busca solo los pendientes vencidos.
CREATE INDEX sender_notices_due_idx ON sender_notices(next_attempt_at) WHERE status = 'PENDING';
