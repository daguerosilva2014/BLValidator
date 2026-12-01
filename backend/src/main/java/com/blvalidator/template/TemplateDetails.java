package com.blvalidator.template;

import java.util.List;

public record TemplateDetails(Template template, List<TemplateField> fields) {
    public TemplateDetails {
        fields = List.copyOf(fields);
    }
}
