package com.finportfolio.risklens.service;

import com.finportfolio.risklens.config.RiskProperties;
import com.finportfolio.risklens.domain.CustomerHistory;
import com.finportfolio.risklens.domain.Decision;
import com.finportfolio.risklens.domain.EvaluationRequest;
import com.finportfolio.risklens.domain.RuleEvaluation;
import com.finportfolio.risklens.domain.RuleHit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Pure, ordered rule engine. Every rule is always evaluated (there is no short-circuit)
 * so the response always explains the complete score.
 */
@Service
public class RiskRuleEngine {

    public static final String HIGH_AMOUNT = "HIGH_AMOUNT";
    public static final String CROSS_BORDER = "CROSS_BORDER";
    public static final String NEW_CUSTOMER_HIGH_AMOUNT = "NEW_CUSTOMER_HIGH_AMOUNT";
    public static final String VELOCITY_24H = "VELOCITY_24H";
    public static final String PRIOR_DECLINE_24H = "PRIOR_DECLINE_24H";

    private static final int MAX_SCORE = 100;

    private final RiskProperties properties;

    public RiskRuleEngine(RiskProperties properties) {
        this.properties = properties;
    }

    public RuleEvaluation evaluate(EvaluationRequest request, CustomerHistory history) {
        RiskProperties.Rules rules = properties.getRules();
        long amount = request.amountMinor();
        List<RuleHit> hits = new ArrayList<>();

        if (amount >= rules.getHighAmountThresholdMinor()) {
            hits.add(new RuleHit(HIGH_AMOUNT, rules.getHighAmountPoints(),
                    "Amount " + amount + " is at or above the high-amount threshold "
                            + rules.getHighAmountThresholdMinor() + "."));
        }
        if (!request.cardCountry().equals(request.ipCountry())) {
            hits.add(new RuleHit(CROSS_BORDER, rules.getCrossBorderPoints(),
                    "Card country " + request.cardCountry() + " differs from IP country "
                            + request.ipCountry() + "."));
        }
        if (history.totalPriorEvaluations() == 0 && amount >= rules.getNewCustomerAmountThresholdMinor()) {
            hits.add(new RuleHit(NEW_CUSTOMER_HIGH_AMOUNT, rules.getNewCustomerPoints(),
                    "No prior evaluations for customer and amount " + amount
                            + " is at or above " + rules.getNewCustomerAmountThresholdMinor() + "."));
        }
        if (history.velocityWindowEvaluations() >= rules.getVelocityPriorCountThreshold()) {
            hits.add(new RuleHit(VELOCITY_24H, rules.getVelocityPoints(),
                    "Customer has " + history.velocityWindowEvaluations() + " prior evaluations within "
                            + rules.getVelocityWindow() + " (threshold "
                            + rules.getVelocityPriorCountThreshold() + ")."));
        }
        if (history.priorDeclineWindowDeclines() >= rules.getPriorDeclineCountThreshold()) {
            hits.add(new RuleHit(PRIOR_DECLINE_24H, rules.getPriorDeclinePoints(),
                    "Customer has " + history.priorDeclineWindowDeclines() + " prior DECLINE evaluations within "
                            + rules.getPriorDeclineWindow() + " (threshold "
                            + rules.getPriorDeclineCountThreshold() + ")."));
        }

        int rawScore = hits.stream().mapToInt(RuleHit::points).sum();
        int score = Math.min(MAX_SCORE, rawScore);
        Decision decision;
        if (score >= rules.getDeclineThreshold()) {
            decision = Decision.DECLINE;
        } else if (score >= rules.getReviewThreshold()) {
            decision = Decision.REVIEW;
        } else {
            decision = Decision.ALLOW;
        }
        return new RuleEvaluation(rawScore, score, decision, hits);
    }
}
