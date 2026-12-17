package com.finportfolio.risklens.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finportfolio.risklens.error.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class IdempotencyKeysTest {

    @Test
    void returnsNullWhenHeaderIsAbsent() {
        assertThat(IdempotencyKeys.validateOrNull(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "demo-cross-1", "Key_123:abc.def-9", "A1", "0"})
    void acceptsValidKeys(String key) {
        assertThat(IdempotencyKeys.validateOrNull(key)).isEqualTo(key);
    }

    @Test
    void acceptsKeyOfExactlyEightyCharacters() {
        String key = "k" + "x".repeat(79);

        assertThat(IdempotencyKeys.validateOrNull(key)).isEqualTo(key);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "-leading-dash", "_leading_underscore", "has space", "abc\n",
            "acentuación", "abc/def"})
    void rejectsInvalidKeysWithUnprocessableEntity(String key) {
        assertThatThrownBy(() -> IdempotencyKeys.validateOrNull(key))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(ex.getCode()).isEqualTo("INVALID_IDEMPOTENCY_KEY");
                    assertThat(ex.getMessage()).startsWith("Idempotency-Key must match ");
                });
    }

    @Test
    void rejectsKeysLongerThanEightyCharacters() {
        String key = "k" + "x".repeat(80);

        assertThatThrownBy(() -> IdempotencyKeys.validateOrNull(key))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Idempotency-Key must match");
    }
}
