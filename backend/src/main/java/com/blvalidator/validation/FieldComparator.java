package com.blvalidator.validation;

import java.text.Normalizer;
import java.util.Locale;

public class FieldComparator {

    private static final String VOWEL_ACCENTS = "(?<=[aeiou])\\p{M}+";
    private static final String PUNCTUATION_AND_WHITESPACE = "[\\p{P}\\p{Z}\\s]+";

    public FieldResult compare(String expected, String found) {
        if (expected == null || expected.isBlank()) {
            throw new IllegalArgumentException("El valor esperado es obligatorio para comparar un campo");
        }
        if (found == null || found.isBlank()) {
            return FieldResult.MISSING;
        }
        if (normalize(expected).equals(normalize(found))) {
            return FieldResult.MATCH;
        }
        return FieldResult.MISMATCH;
    }

    private String convertFullWidthCharacters(String value) {
        StringBuilder converted = new StringBuilder();
        for (char character : value.toCharArray()) {
            if (character >= '\uFF01' && character <= '\uFF5E') {
                character = (char) (character - 0xFEE0);
            }
            converted.append(character);
        }
        return converted.toString();
    }

    private String normalize(String value) {
        String standardWidth = convertFullWidthCharacters(value);
        String lowerCase = standardWidth.toLowerCase(Locale.ROOT);
        String decomposed = Normalizer.normalize(lowerCase, Normalizer.Form.NFD);
        String withoutVowelAccents = decomposed.replaceAll(VOWEL_ACCENTS, "");
        return withoutVowelAccents.replaceAll(PUNCTUATION_AND_WHITESPACE, "");
    }
}
