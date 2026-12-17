package com.finportfolio.risklens.api.dto;

import com.finportfolio.risklens.domain.EvaluationRecord;
import com.finportfolio.risklens.domain.RuleHit;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Public representation of a persisted evaluation. */
public record EvaluationResponse(
        String id,
        String customerId,
        String merchantId,
        long amountMinor,
        String currency,
        String cardCountry,
        String ipCountry,
        int score,
        String decision,
        String rulesVersion,
        String createdAt,
        List<RuleHit> ruleHits,
        boolean replayed) {

    public EvaluationResponse {
        ruleHits = List.copyOf(ruleHits);
    }

    public static EvaluationResponse from(EvaluationRecord record, boolean replayed) {
        return new EvaluationResponse(
                record.id(),
                record.customerId(),
                record.merchantId(),
                record.amountMinor(),
                record.currency(),
                record.cardCountry(),
                record.ipCountry(),
                record.score(),
                record.decision().name(),
                record.rulesVersion(),
                DateTimeFormatter.ISO_INSTANT.format(record.createdAt()),
                record.ruleHits(),
                replayed);
    }
}
