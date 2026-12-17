package com.finportfolio.risklens.service;

import com.finportfolio.risklens.domain.EvaluationRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Computes the canonical SHA-256 payload hash used for idempotency comparisons. */
public final class PayloadHasher {

    private PayloadHasher() {
    }

    /**
     * Request fields cannot contain {@code |}, so joining them with that separator
     * gives a unique canonical form for the validated request.
     */
    public static String hash(EvaluationRequest request) {
        String canonical = String.join("|",
                request.customerId(),
                request.merchantId(),
                Long.toString(request.amountMinor()),
                request.currency(),
                request.cardCountry(),
                request.ipCountry());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available in this JVM", ex);
        }
    }
}
