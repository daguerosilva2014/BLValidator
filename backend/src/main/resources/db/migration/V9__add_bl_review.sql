-- Un PDF por BL, en una tabla aparte para que los listados del historial no carguen los bytes.
CREATE TABLE bl_documents (
    bl_id UUID PRIMARY KEY REFERENCES processed_bls(id),
    content BYTEA NOT NULL,
    size_bytes INTEGER NOT NULL,
    uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT bl_documents_size_positive CHECK (size_bytes > 0)
);

-- La tarea de retención busca por fecha de subida.
CREATE INDEX bl_documents_uploaded_at_idx ON bl_documents(uploaded_at);

-- Candado de reproceso: no es nulo mientras hay un reproceso en curso.
ALTER TABLE processed_bls ADD COLUMN processing_started_at TIMESTAMP WITH TIME ZONE;

-- Quién subió, reprocesó o aprobó. Es nulo en los intentos anteriores a esta migración.
ALTER TABLE validation_attempts ADD COLUMN created_by UUID REFERENCES users(id);
ALTER TABLE validation_attempts ADD COLUMN approved_manually BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE validation_attempts ADD CONSTRAINT validation_attempts_manual_approval_validated
    CHECK (approved_manually = FALSE OR status = 'VALIDATED');
