package com.blvalidator.notice;

import java.util.List;
import java.util.Locale;

import com.blvalidator.template.DocumentSection;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;

/** Redacta el asunto y el texto del aviso. Sin dependencias: se prueba con tests unitarios. */
final class NoticeComposer {
    private static final int MAX_SUBJECT = 998;

    private NoticeComposer() {
    }

    record Content(String subject, String body) {
    }

    /**
     * @param originalSubject asunto del correo con el BL, para responder en el mismo hilo; puede ser nulo.
     * @param fields          resultados del intento; solo se mencionan los que no coinciden o faltan.
     */
    static Content compose(SenderNotice.Kind kind, String blNumber, String fileName, String originalSubject,
                           List<FieldEvaluation> fields, String companyName) {
        String document = describeDocument(blNumber, fileName);
        String body = switch (kind) {
            case CORRECTION -> """
                    Hola:

                    Revisamos %s que nos enviaste y encontramos diferencias con los datos esperados:

                    %s

                    Por favor, envianos el BL corregido respondiendo a este correo.

                    Saludos,
                    %s
                    """.formatted(document, describeProblems(fields), companyName);
            case UNREADABLE -> """
                    Hola:

                    No pudimos leer con seguridad %s que nos enviaste. Puede deberse a la calidad del escaneo o a \
                    que el archivo está dañado.

                    Por favor, envianoslo de nuevo respondiendo a este correo, en lo posible como el PDF original \
                    y no escaneado.

                    Saludos,
                    %s
                    """.formatted(document, companyName);
        };
        return new Content(subject(kind, blNumber, originalSubject), body);
    }

    private static String subject(SenderNotice.Kind kind, String blNumber, String originalSubject) {
        String subject;
        if (originalSubject != null && !originalSubject.isBlank()) {
            String clean = singleLine(originalSubject);
            subject = clean.toLowerCase(Locale.ROOT).startsWith("re:") ? clean : "Re: " + clean;
        } else if (kind == SenderNotice.Kind.CORRECTION) {
            subject = blNumber == null ? "Correcciones al BL" : "Correcciones al BL " + blNumber;
        } else {
            subject = blNumber == null ? "No pudimos leer el BL" : "No pudimos leer el BL " + blNumber;
        }
        return subject.length() <= MAX_SUBJECT ? subject : subject.substring(0, MAX_SUBJECT);
    }

    private static String describeDocument(String blNumber, String fileName) {
        if (blNumber != null) {
            return "el BL " + blNumber;
        }
        return fileName == null ? "el BL" : "el BL del archivo \"" + singleLine(fileName) + "\"";
    }

    private static String describeProblems(List<FieldEvaluation> fields) {
        StringBuilder text = new StringBuilder();
        for (FieldEvaluation field : fields) {
            if (field.result() == FieldResult.MATCH) {
                continue;
            }
            String label = section(field.section()) + " › " + field.name();
            String problem = field.result() == FieldResult.MISSING || field.foundValue() == null
                    ? "no figura"
                    : "dice \"" + singleLine(field.foundValue()) + "\"";
            text.append("- ").append(label).append(": ").append(problem)
                    .append("; debería decir \"").append(singleLine(field.expectedValue())).append("\".\n");
        }
        return text.toString().stripTrailing();
    }

    private static String section(DocumentSection section) {
        return switch (section) {
            case CONSIGNEE -> "Consignee";
            case DESCRIPTION_OF_GOODS -> "Description of goods";
        };
    }

    // Asuntos y valores vienen de terceros (el correo, la lectura del PDF): sin saltos de línea.
    private static String singleLine(String value) {
        return value.replaceAll("[\\r\\n]+", " ").strip();
    }
}
