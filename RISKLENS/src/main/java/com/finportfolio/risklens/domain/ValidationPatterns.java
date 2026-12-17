package com.finportfolio.risklens.domain;

/** Shared validation patterns and their human-readable descriptions. */
public final class ValidationPatterns {

    public static final String IDENTIFIER_REGEX = "^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$";
    public static final String CURRENCY_REGEX = "^[A-Z]{3}$";
    public static final String COUNTRY_REGEX = "^[A-Z]{2}$";

    public static final String IDENTIFIER_MESSAGE =
            "must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters)";
    public static final String CURRENCY_MESSAGE = "must match ^[A-Z]{3}$ (three uppercase letters)";
    public static final String COUNTRY_MESSAGE = "must match ^[A-Z]{2}$ (two uppercase letters)";

    private ValidationPatterns() {
    }
}
