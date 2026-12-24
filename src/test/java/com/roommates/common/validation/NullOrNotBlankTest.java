package com.roommates.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** "Boş" tanımı {@code @NotBlank} ile aynıdır: {@link String#isBlank()}. */
class NullOrNotBlankTest {
    private static ValidatorFactory fabrika;
    private static Validator dogrulayici;

    private record Alan(@NullOrNotBlank String metin) {
    }

    @BeforeAll
    static void kur() {
        fabrika = Validation.buildDefaultValidatorFactory();
        dogrulayici = fabrika.getValidator();
    }

    @AfterAll
    static void kapat() {
        fabrika.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n", "\u2003", "\u3000", "\u2028", "\u001F", " \u2003\u3000 "})
    void blank_isRejected(String metin) {
        assertThat(dogrulayici.validate(new Alan(metin))).hasSize(1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"metin", "\u2003metin\u3000", "iki\nsatır"})
    void nullOrText_isAccepted(String metin) {
        assertThat(dogrulayici.validate(new Alan(metin))).isEmpty();
    }
}
