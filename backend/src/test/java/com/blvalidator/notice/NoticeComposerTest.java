package com.blvalidator.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.blvalidator.template.DocumentSection;
import com.blvalidator.validation.FieldEvaluation;
import com.blvalidator.validation.FieldResult;
import org.junit.jupiter.api.Test;

class NoticeComposerTest {
    private static final List<FieldEvaluation> FIELDS = List.of(
            new FieldEvaluation(DocumentSection.CONSIGNEE, "Razón social", "ACME SA", "ACME SA", FieldResult.MATCH),
            new FieldEvaluation(DocumentSection.CONSIGNEE, "CUIT", "30-12345678-9", "30-12345678-0",
                    FieldResult.MISMATCH),
            new FieldEvaluation(DocumentSection.DESCRIPTION_OF_GOODS, "NCM", "8471.30", null, FieldResult.MISSING));

    @Test
    void aCorrectionListsOnlyTheFieldsWithProblemsAndRepliesInTheSameThread() {
        NoticeComposer.Content content = NoticeComposer.compose(SenderNotice.Kind.CORRECTION, "ABC123", "bl.pdf",
                "BL para revisar", FIELDS, "Importadora Sur");

        assertThat(content.subject()).isEqualTo("Re: BL para revisar");
        assertThat(content.body())
                .contains("Revisamos el BL ABC123 que nos enviaste")
                .contains("- Consignee › CUIT: dice \"30-12345678-0\"; debería decir \"30-12345678-9\".")
                .contains("- Description of goods › NCM: no figura; debería decir \"8471.30\".")
                .doesNotContain("Razón social")
                .endsWith("Saludos,\nImportadora Sur\n");
    }

    @Test
    void anUnreadableNoticeNamesTheFileWhenThereIsNoNumber() {
        NoticeComposer.Content content = NoticeComposer.compose(SenderNotice.Kind.UNREADABLE, null, "escaneo.pdf",
                null, List.of(), "Importadora Sur");

        assertThat(content.subject()).isEqualTo("No pudimos leer el BL");
        assertThat(content.body()).contains("No pudimos leer con seguridad el BL del archivo \"escaneo.pdf\"")
                .contains("Puede deberse a la calidad del escaneo o a que el archivo está dañado.");
    }

    @Test
    void keepsAnExistingReplyPrefixAndRemovesLineBreaksFromThirdPartyText() {
        NoticeComposer.Content content = NoticeComposer.compose(SenderNotice.Kind.CORRECTION, "ABC123", null,
                "RE: BL\r\nBcc: espia@ejemplo.com", FIELDS, "Importadora Sur");

        assertThat(content.subject()).isEqualTo("RE: BL Bcc: espia@ejemplo.com");
    }
}
