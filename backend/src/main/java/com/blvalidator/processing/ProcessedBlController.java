package com.blvalidator.processing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import com.blvalidator.history.BlHistory;
import com.blvalidator.history.BlHistoryService;
import com.blvalidator.history.BlSummary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
    private final CurrentUser currentUser;

    public ProcessedBlController(PdfProcessingService processing, BlHistoryService history,
                                 CurrentUser currentUser) {
        this.processing = processing;
        this.history = history;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<BlSummary> list() {
        return history.listSummaries(currentUser.clientId());
    }

    @GetMapping("/{blId}")
    public BlHistory detail(@PathVariable UUID blId) {
        return history.getHistory(currentUser.clientId(), blId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public BlHistory upload(@RequestParam("file") MultipartFile file) {
        byte[] pdf = readPdf(file);
        BlProcessingResult result = processing.process(currentUser.clientId(), pdf);
        return history.getHistory(currentUser.clientId(), result.blId());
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
