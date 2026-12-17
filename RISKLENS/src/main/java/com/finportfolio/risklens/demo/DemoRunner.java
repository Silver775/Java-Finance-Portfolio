package com.finportfolio.risklens.demo;

import com.finportfolio.risklens.api.dto.EvaluationResponse;
import com.finportfolio.risklens.api.dto.HealthResponse;
import com.finportfolio.risklens.domain.EvaluationRequest;
import com.finportfolio.risklens.domain.RuleHit;
import com.finportfolio.risklens.error.ApiException;
import com.finportfolio.risklens.service.EvaluationService;
import com.finportfolio.risklens.service.HealthService;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Deterministic scripted walkthrough used by {@code java -jar risklens-1.0.0.jar demo}.
 * It runs against the demo profile (in-memory H2, fixed clock and sequential ids).
 */
@Component
public class DemoRunner {

    private static final String CUSTOMER_ALLOW = "CUST-DEMO-ALLOW";
    private static final String CUSTOMER_VELOCITY = "CUST-DEMO-VELOCITY";
    private static final String CUSTOMER_CROSS = "CUST-DEMO-CROSS";
    private static final String CUSTOMER_DECLINE = "CUST-DEMO-DECLINE";
    private static final String MERCHANT_ALLOW = "MER-1001";
    private static final String MERCHANT_VELOCITY = "MER-2001";
    private static final String MERCHANT_CROSS = "MER-3001";
    private static final String MERCHANT_DECLINE = "MER-4001";

    private final EvaluationService evaluations;
    private final HealthService healthService;

    public DemoRunner(EvaluationService evaluations, HealthService healthService) {
        this.evaluations = evaluations;
        this.healthService = healthService;
    }

    public int run() {
        StringBuilder out = new StringBuilder();
        out.append("RISKLENS deterministic demo\n");
        out.append("===========================\n");
        out.append("Profile: demo (web server disabled, in-memory H2, fixed clock 2026-01-15T10:00:00Z, ")
                .append("sequential ids)\n\n");

        int step = 0;
        printStep(out, ++step, "allow: low-value domestic payment",
                evaluations.create(payment(CUSTOMER_ALLOW, MERCHANT_ALLOW, 2500, "EUR", "DE", "DE"),
                        "demo-allow-1"));

        for (int seed = 1; seed <= 3; seed++) {
            printStep(out, ++step, "velocity seed " + seed,
                    evaluations.create(payment(CUSTOMER_VELOCITY, MERCHANT_VELOCITY, 1000, "EUR", "DE", "DE"),
                            "demo-velocity-" + seed));
        }
        printStep(out, ++step, "velocity trigger: 4th payment in 24h window",
                evaluations.create(payment(CUSTOMER_VELOCITY, MERCHANT_VELOCITY, 100_000, "EUR", "DE", "DE"),
                        "demo-velocity-4"));

        EvaluationRequest crossRequest = payment(CUSTOMER_CROSS, MERCHANT_CROSS, 60_000, "EUR", "DE", "FR");
        printStep(out, ++step, "new customer + high amount + cross-border",
                evaluations.create(crossRequest, "demo-cross-1"));
        printStep(out, ++step, "replay: same Idempotency-Key and payload",
                evaluations.create(crossRequest, "demo-cross-1"));

        try {
            evaluations.create(payment(CUSTOMER_CROSS, MERCHANT_CROSS, 65_000, "EUR", "DE", "FR"), "demo-cross-1");
            throw new IllegalStateException("demo invariant failed: expected 409 IDEMPOTENCY_KEY_REUSED");
        } catch (ApiException ex) {
            out.append(String.format(Locale.ROOT, "[%02d] %-44s -> %d %s\n", ++step,
                    "reuse Idempotency-Key with different amount", ex.getStatus().value(), ex.getCode()));
        }

        printStep(out, ++step, "decline: new customer + high amount + cross-border",
                evaluations.create(payment(CUSTOMER_DECLINE, MERCHANT_DECLINE, 150_000, "USD", "US", "NG"),
                        "demo-decline-1"));
        printStep(out, ++step, "prior-decline review: cross-border after decline",
                evaluations.create(payment(CUSTOMER_DECLINE, MERCHANT_DECLINE, 1000, "EUR", "DE", "FR"),
                        "demo-decline-2"));

        HealthResponse health = healthService.health();
        out.append('\n');
        out.append(String.format(Locale.ROOT,
                "[health] status=%s version=%s rulesVersion=%s counts=ALLOW:%d REVIEW:%d DECLINE:%d total:%d\n",
                health.status(), health.version(), health.rulesVersion(),
                health.counts().getOrDefault("ALLOW", 0L),
                health.counts().getOrDefault("REVIEW", 0L),
                health.counts().getOrDefault("DECLINE", 0L),
                health.counts().getOrDefault("total", 0L)));
        out.append("Demo completed successfully.\n");

        System.out.print(out);
        System.out.flush();
        return 0;
    }

    private static EvaluationRequest payment(String customerId, String merchantId, long amountMinor,
            String currency, String cardCountry, String ipCountry) {
        return new EvaluationRequest(customerId, merchantId, amountMinor, currency, cardCountry, ipCountry);
    }

    private static void printStep(StringBuilder out, int step, String label, EvaluationResponse response) {
        String hits = response.ruleHits().isEmpty()
                ? "none"
                : response.ruleHits().stream().map(RuleHit::code).collect(Collectors.joining("+"));
        int status = response.replayed() ? 200 : 201;
        out.append(String.format(Locale.ROOT, "[%02d] %-44s -> %d %-7s score=%-3d hits=%s id=%s%s\n",
                step, label, status, response.decision(), response.score(), hits, response.id(),
                response.replayed() ? " replayed=true" : ""));
    }
}
