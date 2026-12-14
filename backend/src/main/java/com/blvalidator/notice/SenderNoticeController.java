package com.blvalidator.notice;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Avisos al remitente. ADMIN y USER pueden pedirlos, igual que revisar un BL: por eso no hay @PreAuthorize. */
@RestController
@RequestMapping("/api/v1/processed-bls/{blId}")
public class SenderNoticeController {
    private final SenderNoticeService notices;
    private final CurrentUser currentUser;

    public SenderNoticeController(SenderNoticeService notices, CurrentUser currentUser) {
        this.notices = notices;
        this.currentUser = currentUser;
    }

    @GetMapping("/sender-notice-preview")
    public NoticePreview preview(@PathVariable UUID blId) {
        return NoticePreview.from(notices.preview(currentUser.clientId(), blId));
    }

    /** 202: el aviso queda pendiente y se envía en segundo plano. */
    @PostMapping("/sender-notices")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public NoticeResponse request(@PathVariable UUID blId) {
        return NoticeResponse.from(notices.request(currentUser.clientId(), currentUser.userId(), blId));
    }

    @GetMapping("/sender-notices")
    public List<NoticeResponse> list(@PathVariable UUID blId) {
        return notices.list(currentUser.clientId(), blId).stream().map(NoticeResponse::from).toList();
    }

    public record NoticePreview(SenderNotice.Kind kind, String recipient, String subject, String body) {
        static NoticePreview from(NoticeDraft draft) {
            return new NoticePreview(draft.kind(), draft.recipient(), draft.subject(), draft.body());
        }
    }

    /** {@code lastError} explica el último fallo; {@code nextAttemptAt} es nulo si ya no hay reintentos. */
    public record NoticeResponse(UUID id, UUID attemptId, SenderNotice.Kind kind, SenderNotice.Status status,
                                 String recipient, String subject, Instant requestedAt, int sendAttempts,
                                 @Nullable Instant nextAttemptAt, @Nullable Instant sentAt,
                                 @Nullable String lastError) {
        static NoticeResponse from(SenderNotice notice) {
            return new NoticeResponse(notice.getId(), notice.getAttemptId(), notice.getKind(), notice.getStatus(),
                    notice.getRecipient(), notice.getSubject(), notice.getRequestedAt(), notice.getSendAttempts(),
                    notice.getNextAttemptAt(), notice.getSentAt(), notice.getLastError());
        }
    }
}
