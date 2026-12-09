-- Registro de auditoría: qué pasó, en qué empresa, quién lo hizo y cuándo (E6c). Solo se agregan filas.
CREATE TABLE audit_events (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    area VARCHAR(16) NOT NULL,
    action VARCHAR(40) NOT NULL,
    target_type VARCHAR(20) NOT NULL,
    target_id UUID,
    -- Nulo cuando lo hizo el sistema (ingesta por correo, envío de avisos).
    actor_user_id UUID REFERENCES users(id),
    -- Copia del email en ese momento: el registro no cambia aunque cambie la cuenta.
    actor_email VARCHAR(320),
    summary VARCHAR(1000) NOT NULL,
    CONSTRAINT audit_events_area_valid CHECK (area IN ('ACCOUNT', 'CONFIGURATION', 'BL')),
    CONSTRAINT audit_events_actor_complete CHECK ((actor_user_id IS NULL) = (actor_email IS NULL))
);

-- La consulta siempre es "los eventos de esta empresa, del más reciente al más viejo".
CREATE INDEX audit_events_client_time_idx ON audit_events (client_id, occurred_at DESC);

-- Inmutable también fuera de la aplicación: ni un error del código ni alguien con psql puede reescribir la historia.
CREATE FUNCTION audit_events_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_events es de solo agregado: no se permite %', TG_OP;
END;
$$;

CREATE TRIGGER audit_events_no_changes
    BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW EXECUTE FUNCTION audit_events_append_only();

CREATE TRIGGER audit_events_no_truncate
    BEFORE TRUNCATE ON audit_events
    FOR EACH STATEMENT EXECUTE FUNCTION audit_events_append_only();
