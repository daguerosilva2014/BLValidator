package com.blvalidator.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FieldComparatorTest {
    private final FieldComparator comparator = new FieldComparator();

    @Test
    void ignoresCaseAccentsWhitespaceAndPunctuation() {
        assertThat(comparator.compare("Puerto de Buenos Aires", "PUERTO  DE BUENOS, AIRES"))
                .isEqualTo(FieldResult.MATCH);
        assertThat(comparator.compare("Córdoba", "cordoba"))
                .isEqualTo(FieldResult.MATCH);
        assertThat(comparator.compare("CO\u0301RDOBA", "córdoba"))
                .isEqualTo(FieldResult.MATCH);
    }

    @Test
    void comparesFullWidthLettersAndDigits() {
        assertThat(comparator.compare("EMPRESA 123", "ＥＭＰＲＥＳＡ　１２３"))
                .isEqualTo(FieldResult.MATCH);
        assertThat(comparator.compare("EMPRESA 123", "ＥＭＰＲＥＳＡ　１２４"))
                .isEqualTo(FieldResult.MISMATCH);
    }

    @Test
    void spellingDifferencesFailIncludingLetterEnye() {
        assertThat(comparator.compare("Buenos Aires", "Buenos Airez"))
                .isEqualTo(FieldResult.MISMATCH);
        assertThat(comparator.compare("año", "ano"))
                .isEqualTo(FieldResult.MISMATCH);
    }

    @Test
    void missingFoundValueIsNotAMismatch() {
        assertThat(comparator.compare("Puerto", null)).isEqualTo(FieldResult.MISSING);
        assertThat(comparator.compare("Puerto", " \t ")).isEqualTo(FieldResult.MISSING);
    }

    @Test
    void aFieldWithoutAnExpectedValueCannotBeCompared() {
        assertThatThrownBy(() -> comparator.compare(null, "Puerto"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> comparator.compare(" ", "Puerto"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
