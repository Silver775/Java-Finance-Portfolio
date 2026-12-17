package com.finportfolio.risklens.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finportfolio.risklens.domain.EvaluationRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class PayloadHasherTest {

    private static final EvaluationRequest BASE =
            new EvaluationRequest("CUST-1", "MER-1", 60_000L, "EUR", "DE", "FR");

    @Test
    void producesStableLowercaseSha256Hex() {
        String hash = PayloadHasher.hash(BASE);

        assertThat(hash).hasSize(64).matches("^[0-9a-f]{64}$");
        assertThat(PayloadHasher.hash(new EvaluationRequest("CUST-1", "MER-1", 60_000L, "EUR", "DE", "FR")))
                .isEqualTo(hash);
        assertThat(hash).isEqualTo("0bcc296b250e28ea77da898a584dccfcda7b19713b411346d211e11c0dba86a3");
    }

    @Test
    void changesWhenAnyFieldChanges() {
        String baseHash = PayloadHasher.hash(BASE);
        List<EvaluationRequest> variants = List.of(
                new EvaluationRequest("CUST-2", "MER-1", 60_000L, "EUR", "DE", "FR"),
                new EvaluationRequest("CUST-1", "MER-2", 60_000L, "EUR", "DE", "FR"),
                new EvaluationRequest("CUST-1", "MER-1", 60_001L, "EUR", "DE", "FR"),
                new EvaluationRequest("CUST-1", "MER-1", 60_000L, "USD", "DE", "FR"),
                new EvaluationRequest("CUST-1", "MER-1", 60_000L, "EUR", "AT", "FR"),
                new EvaluationRequest("CUST-1", "MER-1", 60_000L, "EUR", "DE", "US"));

        assertThat(variants).allSatisfy(variant -> assertThat(PayloadHasher.hash(variant)).isNotEqualTo(baseHash));
    }
}
