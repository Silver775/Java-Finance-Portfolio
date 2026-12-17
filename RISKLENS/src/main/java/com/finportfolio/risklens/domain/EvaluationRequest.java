package com.finportfolio.risklens.domain;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Validated payment evaluation request accepted by {@code POST /evaluations}. */
public record EvaluationRequest(
        @NotNull(message = "must not be null")
        @Pattern(regexp = ValidationPatterns.IDENTIFIER_REGEX, message = ValidationPatterns.IDENTIFIER_MESSAGE)
        String customerId,

        @NotNull(message = "must not be null")
        @Pattern(regexp = ValidationPatterns.IDENTIFIER_REGEX, message = ValidationPatterns.IDENTIFIER_MESSAGE)
        String merchantId,

        @NotNull(message = "must not be null")
        @Min(value = 1, message = "must be greater than or equal to 1")
        Long amountMinor,

        @NotNull(message = "must not be null")
        @Pattern(regexp = ValidationPatterns.CURRENCY_REGEX, message = ValidationPatterns.CURRENCY_MESSAGE)
        String currency,

        @NotNull(message = "must not be null")
        @Pattern(regexp = ValidationPatterns.COUNTRY_REGEX, message = ValidationPatterns.COUNTRY_MESSAGE)
        String cardCountry,

        @NotNull(message = "must not be null")
        @Pattern(regexp = ValidationPatterns.COUNTRY_REGEX, message = ValidationPatterns.COUNTRY_MESSAGE)
        String ipCountry) {
}
