package com.finportfolio.risklens.domain;

import java.time.Instant;
import java.util.List;

/** Persisted evaluation with its ordered rule hits. */
public record EvaluationRecord(
        long seq,
        String id,
        String customerId,
        String merchantId,
        long amountMinor,
        String currency,
        String cardCountry,
        String ipCountry,
        String idempotencyKey,
        String payloadHash,
        int score,
        Decision decision,
        String rulesVersion,
        Instant createdAt,
        List<RuleHit> ruleHits) {

    public EvaluationRecord {
        ruleHits = List.copyOf(ruleHits);
    }

    public EvaluationRecord withRuleHits(List<RuleHit> hits) {
        return new EvaluationRecord(seq, id, customerId, merchantId, amountMinor, currency,
                cardCountry, ipCountry, idempotencyKey, payloadHash, score, decision,
                rulesVersion, createdAt, hits);
    }
}
