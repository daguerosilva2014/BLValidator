package com.blvalidator.processing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import com.blvalidator.common.PageResponse;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.BlSource;
import com.blvalidator.history.BlSummary;
import com.blvalidator.history.BlSummaryFilter;
import com.blvalidator.validation.ValidationResult;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

// BlHistory y BlSummary son records de solo lectura (no entidades JPA), por eso se exponen directamente.
@RestController
@RequestMapping("/api/v1/processed-bls")
public class ProcessedBlController {
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final PdfProcessingService processing;
    private final BlHistoryService history;
    private final BlReviewService review;
    private final CurrentUser currentUser;

    public ProcessedBlController(PdfProcessingService processing, BlHistoryService history,
                                 BlReviewService review, CurrentUser currentUser) {
        this.processing = processing;
        this.history = history;
        this.review = review;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<BlSummary> list(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size,
                                        @RequestParam(required = false) ValidationResult.Status status,
                                        @RequestParam(required = false) BlSource source,
                                        @RequestParam(required = false) String blNumber,
                                        @RequestParam(required = false) Instant from,
                                        @RequestParam(required = false) Instant to) {
        BlSummaryFilter filter = new BlSummaryFilter(status, source, blNumber, from, to);
        return history.listSummaries(currentUser.clientId(), filter, page, size);
    }

    @GetMapping("/{blId}")
    public BlHistory detail(@PathVariable UUID blId) {
        return history.getHistory(currentUser.clientId(), blId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public BlHistory upload(@RequestParam("file") MultipartFile file) {
        byte[] pdf = readPdf(file);
        BlProcessingResult result = processing.process(currentUser.clientId(), currentUser.userId(), pdf);
        return history.getHistory(currentUser.clientId(), result.blId());
    }

    // ADMIN y USER pueden revisar: por eso no hay @PreAuthorize.
    @PostMapping("/{blId}/reprocess")
    public BlHistory reprocess(@PathVariable UUID blId) {
        return review.reprocess(currentUser.clientId(), currentUser.userId(), blId);
    }

    @PostMapping("/{blId}/approve")
    public BlHistory approve(@PathVariable UUID blId) {
        return review.approve(currentUser.clientId(), currentUser.userId(), blId);
    }

    @GetMapping("/{blId}/document")
    public ResponseEntity<byte[]> document(@PathVariable UUID blId) {
        byte[] pdf = review.document(currentUser.clientId(), blId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                // inline: el navegador lo muestra en lugar de descargarlo.
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename("bl-" + blId + ".pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(pdf);
    }

    private byte[] readPdf(MultipartFile file) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalArgumentException("No se pudo leer el archivo");
        }
        // Se comprueba la firma del contenido: el nombre y el tipo declarados los decide el navegador.
        if (content.length < PDF_SIGNATURE.length
                || !Arrays.equals(Arrays.copyOf(content, PDF_SIGNATURE.length), PDF_SIGNATURE)) {
            throw new IllegalArgumentException("El archivo no es un PDF");
        }
        return content;
    }
}
