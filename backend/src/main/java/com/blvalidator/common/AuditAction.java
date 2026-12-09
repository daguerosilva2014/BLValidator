package com.blvalidator.common;

/** Catálogo de acciones que se auditan. Lecturas, vistas previas, pruebas de conexión e inicios de sesión no. */
public enum AuditAction {
    COMPANY_REGISTERED(Area.ACCOUNT, "COMPANY"),
    USER_INVITED(Area.ACCOUNT, "USER"),
    USER_ENABLED(Area.ACCOUNT, "USER"),
    USER_DISABLED(Area.ACCOUNT, "USER"),
    PASSWORD_CHANGED(Area.ACCOUNT, "USER"),
    SESSIONS_REVOKED(Area.ACCOUNT, "USER"),

    TEMPLATE_CREATED(Area.CONFIGURATION, "TEMPLATE"),
    TEMPLATE_FIELD_ADDED(Area.CONFIGURATION, "TEMPLATE_FIELD"),
    TEMPLATE_FIELD_UPDATED(Area.CONFIGURATION, "TEMPLATE_FIELD"),
    TEMPLATE_FIELD_DELETED(Area.CONFIGURATION, "TEMPLATE_FIELD"),
    CARRIER_CREATED(Area.CONFIGURATION, "CARRIER"),
    CARRIER_UPDATED(Area.CONFIGURATION, "CARRIER"),
    MAILBOX_CREATED(Area.CONFIGURATION, "MAILBOX"),
    MAILBOX_UPDATED(Area.CONFIGURATION, "MAILBOX"),
    MAILBOX_DELETED(Area.CONFIGURATION, "MAILBOX"),

    BL_UPLOADED(Area.BL, "BL"),
    BL_RECEIVED_BY_EMAIL(Area.BL, "BL"),
    BL_REPROCESSED(Area.BL, "BL"),
    BL_APPROVED_MANUALLY(Area.BL, "BL"),
    SENDER_NOTICE_REQUESTED(Area.BL, "SENDER_NOTICE"),
    SENDER_NOTICE_FAILED(Area.BL, "SENDER_NOTICE");

    public enum Area {
        ACCOUNT,
        CONFIGURATION,
        BL
    }

    private final Area area;
    private final String targetType;

    AuditAction(Area area, String targetType) {
        this.area = area;
        this.targetType = targetType;
    }

    public Area area() {
        return area;
    }

    public String targetType() {
        return targetType;
    }
}
