-- De dónde vino cada BL: subido a mano o recibido por correo (con el remitente). Los existentes son subidas.
ALTER TABLE processed_bls ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'UPLOAD';
ALTER TABLE processed_bls ADD COLUMN received_from VARCHAR(320);
ALTER TABLE processed_bls ADD CONSTRAINT processed_bls_source_valid CHECK (source IN ('UPLOAD', 'EMAIL'));
ALTER TABLE processed_bls ADD CONSTRAINT processed_bls_sender_only_email
    CHECK (received_from IS NULL OR source = 'EMAIL');
