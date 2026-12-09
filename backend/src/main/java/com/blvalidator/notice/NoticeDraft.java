package com.blvalidator.notice;

import java.util.UUID;

/** Aviso armado y listo para mostrar como vista previa o para guardar. */
public record NoticeDraft(UUID blId, UUID attemptId, UUID mailboxId, SenderNotice.Kind kind, String recipient,
                          String subject, String body, String inReplyTo) {
}
