package com.blvalidator.validation;

public enum ErrorReason {
    CARRIER_NOT_FOUND,
    NO_EVALUABLE_FIELDS,
    BL_NUMBER_NOT_FOUND,
    DOCUMENT_UNREADABLE,
    // Falló el proveedor de lectura (conexión, límite o respuesta inválida); no dice nada del documento.
    READING_SERVICE_FAILED
}
