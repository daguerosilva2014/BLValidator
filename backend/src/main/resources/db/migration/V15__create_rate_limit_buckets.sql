-- Estado del límite de intentos (Bucket4j). La clave es "accion:" + SHA-256 de email/IP: no guarda datos personales.
-- state lo escribe Bucket4j en su formato binario; expires_at son milisegundos desde 1970, para la limpieza.
CREATE TABLE rate_limit_buckets (
    id VARCHAR(80) PRIMARY KEY,
    state BYTEA,
    expires_at BIGINT
);

CREATE INDEX rate_limit_buckets_expires_at_idx ON rate_limit_buckets(expires_at);
