package com.finportfolio.risklens.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finportfolio.risklens.config.RiskProperties;
import com.finportfolio.risklens.domain.CustomerHistory;
import com.finportfolio.risklens.domain.Decision;
import com.finportfolio.risklens.domain.EvaluationRequest;
import com.finportfolio.risklens.domain.RuleEvaluation;
import com.finportfolio.risklens.domain.RuleHit;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RiskRuleEngineTest {

    private static EvaluationRequest request(long amountMinor, String currency, String cardCountry, String ipCountry) {
        return new EvaluationRequest("CUST-1", "MER-1", amountMinor, currency, cardCountry, ipCountry);
    }

    private static CustomerHistory history(long total, long velocityWindow, long declines) {
        return new CustomerHistory(total, velocityWindow, declines);
    }

    private static RiskProperties defaultProperties() {
        return new RiskProperties();
    }

    @Test
    void returnsAllowWithNoHitsForLowValueDomesticPaymentOfKnownCustomer() {
        RuleEvaluation result = new RiskRuleEngine(defaultProperties())
                .evaluate(request(2500, "EUR", "DE", "DE"), history(2, 1, 0));

        assertThat(result.rawScore()).isZero();
        assertThat(result.score()).isZero();
        assertThat(result.decision()).isEqualTo(Decision.ALLOW);
        assertThat(result.hits()).isEmpty();
    }

    @Test
    void hitsHighAmountAtInclusiveThreshold() {
        RiskRuleEngine engine = new RiskRuleEngine(defaultProperties());

        RuleEvaluation atThreshold = engine.evaluate(request(100_000, "EUR", "DE", "DE"), history(1, 0, 0));
        RuleEvaluation below = engine.evaluate(request(99_999, "EUR", "DE", "DE"), history(1, 0, 0));

        assertThat(atThreshold.hits()).containsExactly(new RuleHit("HIGH_AMOUNT", 30,
                "Amount 100000 is at or above the high-amount threshold 100000."));
        assertThat(atThreshold.score()).isEqualTo(30);
        assertThat(atThreshold.decision()).isEqualTo(Decision.REVIEW);
        assertThat(below.hits()).isEmpty();
        assertThat(below.decision()).isEqualTo(Decision.ALLOW);
    }

    @Test
    void hitsCrossBorderWhenCardAndIpCountriesDiffer() {
        RuleEvaluation result = new RiskRuleEngine(defaultProperties())
                .evaluate(request(2500, "EUR", "DE", "FR"), history(1, 0, 0));

        assertThat(result.hits()).containsExactly(new RuleHit("CROSS_BORDER", 20,
                "Card country DE differs from IP country FR."));
        assertThat(result.score()).isEqualTo(20);
        assertThat(result.decision()).isEqualTo(Decision.ALLOW);
    }

    @Test
    void hitsNewCustomerHighAmountOnlyWithoutPriorEvaluationsAndAtThreshold() {
        RiskRuleEngine engine = new RiskRuleEngine(defaultProperties());

        RuleEvaluation firstTime = engine.evaluate(request(50_000, "EUR", "DE", "DE"), history(0, 0, 0));
        RuleEvaluation belowThreshold = engine.evaluate(request(49_999, "EUR", "DE", "DE"), history(0, 0, 0));
        RuleEvaluation returning = engine.evaluate(request(50_000, "EUR", "DE", "DE"), history(1, 0, 0));

        assertThat(firstTime.hits()).containsExactly(new RuleHit("NEW_CUSTOMER_HIGH_AMOUNT", 25,
                "No prior evaluations for customer and amount 50000 is at or above 50000."));
        assertThat(belowThreshold.hits()).isEmpty();
        assertThat(returning.hits()).isEmpty();
    }

    @Test
    void hitsVelocityAtThresholdAndReportsWindow() {
        RiskRuleEngine engine = new RiskRuleEngine(defaultProperties());

        RuleEvaluation atThreshold = engine.evaluate(request(1000, "EUR", "DE", "DE"), history(10, 3, 0));
        RuleEvaluation below = engine.evaluate(request(1000, "EUR", "DE", "DE"), history(2, 2, 0));

        assertThat(atThreshold.hits()).containsExactly(new RuleHit("VELOCITY_24H", 20,
                "Customer has 3 prior evaluations within PT24H (threshold 3)."));
        assertThat(below.hits()).isEmpty();
    }

    @Test
    void hitsPriorDeclineWhenCustomerHasRecentDecline() {
        RiskRuleEngine engine = new RiskRuleEngine(defaultProperties());

        RuleEvaluation withDecline = engine.evaluate(request(1000, "EUR", "DE", "FR"), history(2, 1, 1));
        RuleEvaluation withoutDecline = engine.evaluate(request(1000, "EUR", "DE", "FR"), history(2, 1, 0));

        assertThat(withDecline.hits()).containsExactly(
                new RuleHit("CROSS_BORDER", 20, "Card country DE differs from IP country FR."),
                new RuleHit("PRIOR_DECLINE_24H", 15,
                        "Customer has 1 prior DECLINE evaluations within PT24H (threshold 1)."));
        assertThat(withDecline.rawScore()).isEqualTo(35);
        assertThat(withDecline.decision()).isEqualTo(Decision.REVIEW);
        assertThat(withoutDecline.hits()).containsExactly(
                new RuleHit("CROSS_BORDER", 20, "Card country DE differs from IP country FR."));
    }

    @Test
    void keepsFixedRuleOrderAndCapsScoreAtOneHundred() {
        RiskProperties properties = defaultProperties();
        RuleEvaluation result = new RiskRuleEngine(properties)
                .evaluate(request(150_000, "USD", "US", "NG"), history(0, 3, 1));

        assertThat(result.hits()).extracting(RuleHit::code).containsExactly(
                "HIGH_AMOUNT", "CROSS_BORDER", "NEW_CUSTOMER_HIGH_AMOUNT", "VELOCITY_24H", "PRIOR_DECLINE_24H");
        assertThat(result.rawScore()).isEqualTo(110);
        assertThat(result.score()).isEqualTo(100);
        assertThat(result.decision()).isEqualTo(Decision.DECLINE);
    }

    @Test
    void appliesConfiguredPointsThresholdsAndWindows() {
        RiskProperties properties = defaultProperties();
        RiskProperties.Rules rules = properties.getRules();
        rules.setHighAmountThresholdMinor(200_000);
        rules.setHighAmountPoints(40);
        rules.setCrossBorderPoints(10);
        rules.setNewCustomerAmountThresholdMinor(80_000);
        rules.setNewCustomerPoints(5);
        rules.setVelocityPriorCountThreshold(2);
        rules.setVelocityWindow(Duration.ofMinutes(30));
        rules.setVelocityPoints(15);
        rules.setPriorDeclineCountThreshold(2);
        rules.setPriorDeclineWindow(Duration.ofHours(6));
        rules.setPriorDeclinePoints(50);
        rules.setReviewThreshold(25);
        rules.setDeclineThreshold(90);
        RiskRuleEngine engine = new RiskRuleEngine(properties);

        RuleEvaluation belowHigh = engine.evaluate(request(199_999, "EUR", "DE", "DE"), history(1, 0, 0));
        RuleEvaluation configured = engine.evaluate(request(200_000, "EUR", "DE", "FR"), history(1, 2, 1));
        RuleEvaluation decline = engine.evaluate(request(200_000, "USD", "US", "NG"), history(1, 2, 2));

        assertThat(belowHigh.hits()).isEmpty();
        assertThat(belowHigh.score()).isZero();
        assertThat(configured.hits()).extracting(RuleHit::code)
                .containsExactly("HIGH_AMOUNT", "CROSS_BORDER", "VELOCITY_24H");
        assertThat(configured.rawScore()).isEqualTo(65);
        assertThat(configured.decision()).isEqualTo(Decision.REVIEW);
        assertThat(configured.hits().get(0).description()).contains("threshold 200000");
        assertThat(decline.hits()).extracting(RuleHit::code)
                .containsExactly("HIGH_AMOUNT", "CROSS_BORDER", "VELOCITY_24H", "PRIOR_DECLINE_24H");
        assertThat(decline.hits().get(2).description()).contains("PT30M", "threshold 2");
        assertThat(decline.hits().get(3).description()).contains("PT6H", "threshold 2");
        assertThat(decline.rawScore()).isEqualTo(115);
        assertThat(decline.score()).isEqualTo(100);
        assertThat(decline.decision()).isEqualTo(Decision.DECLINE);
    }

    @Test
    void newCustomerRuleUsesCustomThresholdAndCanCombineWithCrossBorderForReview() {
        RiskProperties properties = defaultProperties();
        properties.getRules().setNewCustomerAmountThresholdMinor(10_000);
        RiskRuleEngine engine = new RiskRuleEngine(properties);

        RuleEvaluation result = engine.evaluate(request(10_000, "EUR", "DE", "FR"), history(0, 0, 0));

        assertThat(result.hits()).extracting(RuleHit::code).containsExactly("CROSS_BORDER", "NEW_CUSTOMER_HIGH_AMOUNT");
        assertThat(result.score()).isEqualTo(45);
        assertThat(result.decision()).isEqualTo(Decision.REVIEW);
    }

    @Test
    void decisionBoundariesMatchReviewAndDeclineThresholds() {
        RiskProperties reviewAt30 = defaultProperties();
        reviewAt30.getRules().setCrossBorderPoints(30);
        RiskProperties belowReview = defaultProperties();
        belowReview.getRules().setCrossBorderPoints(29);
        RiskProperties declineAt70 = defaultProperties();
        declineAt70.getRules().setHighAmountPoints(70);
        RiskProperties belowDecline = defaultProperties();
        belowDecline.getRules().setHighAmountPoints(69);

        RuleEvaluation exactlyReview = new RiskRuleEngine(reviewAt30)
                .evaluate(request(1000, "EUR", "DE", "FR"), history(1, 0, 0));
        RuleEvaluation justBelowReview = new RiskRuleEngine(belowReview)
                .evaluate(request(1000, "EUR", "DE", "FR"), history(1, 0, 0));
        RuleEvaluation exactlyDecline = new RiskRuleEngine(declineAt70)
                .evaluate(request(100_000, "EUR", "DE", "DE"), history(1, 0, 0));
        RuleEvaluation justBelowDecline = new RiskRuleEngine(belowDecline)
                .evaluate(request(100_000, "EUR", "DE", "DE"), history(1, 0, 0));

        assertThat(exactlyReview.decision()).isEqualTo(Decision.REVIEW);
        assertThat(exactlyReview.score()).isEqualTo(30);
        assertThat(justBelowReview.decision()).isEqualTo(Decision.ALLOW);
        assertThat(exactlyDecline.decision()).isEqualTo(Decision.DECLINE);
        assertThat(exactlyDecline.score()).isEqualTo(70);
        assertThat(justBelowDecline.decision()).isEqualTo(Decision.REVIEW);
        assertThat(justBelowDecline.score()).isEqualTo(69);
    }
}
