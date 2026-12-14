-- El alta de una empresa envía un enlace para elegir la contraseña, que confirma que el email es de quien se registra.
ALTER TABLE password_tokens DROP CONSTRAINT password_tokens_purpose_valid;
ALTER TABLE password_tokens ADD CONSTRAINT password_tokens_purpose_valid
    CHECK (purpose IN ('RESET', 'INVITATION', 'REGISTRATION'));
