package com.finportfolio.risklens.service;

import com.finportfolio.risklens.error.ApiException;
import java.util.regex.Pattern;

/** Validation for the optional {@code Idempotency-Key} header. */
public final class IdempotencyKeys {

    public static final String DESCRIPTION =
            "^[A-Za-z0-9][A-Za-z0-9_.:-]*$ with 1 to 80 characters";

    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.:-]{0,79}$");

    private IdempotencyKeys() {
    }

    /**
     * Returns {@code null} when the header is absent, the key when valid, or throws
     * a 422 {@code INVALID_IDEMPOTENCY_KEY} API exception.
     */
    public static String validateOrNull(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        if (!KEY_PATTERN.matcher(rawKey).matches()) {
            throw ApiException.invalidIdempotencyKey("Idempotency-Key must match " + DESCRIPTION + ".");
        }
        return rawKey;
    }
}
