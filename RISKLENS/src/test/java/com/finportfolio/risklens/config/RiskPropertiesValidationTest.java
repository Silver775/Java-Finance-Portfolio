package com.finportfolio.risklens.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Duration;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RiskPropertiesValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static Set<ConstraintViolation<RiskProperties>> validate(Consumer<RiskProperties> mutation) {
        RiskProperties properties = new RiskProperties();
        mutation.accept(properties);
        return validator.validate(properties);
    }

    private static void assertInvalid(Consumer<RiskProperties> mutation, String expectedPath) {
        assertThat(validate(mutation)).extracting(v -> v.getPropertyPath().toString())
                .contains(expectedPath);
    }

    @Test
    void defaultPropertiesAreValid() {
        assertThat(validator.validate(new RiskProperties())).isEmpty();
        assertThat(new RiskProperties().getRulesVersion()).isEqualTo("1");
    }

    @Test
    void rejectsBlankOrTooLongRulesVersion() {
        assertInvalid(p -> p.setRulesVersion(" "), "rulesVersion");
        assertInvalid(p -> p.setRulesVersion(null), "rulesVersion");
        assertInvalid(p -> p.setRulesVersion("v".repeat(21)), "rulesVersion");
    }

    @Test
    void rejectsOutOfRangeThresholdsAndPoints() {
        assertInvalid(p -> p.getRules().setHighAmountThresholdMinor(0), "rules.highAmountThresholdMinor");
        assertInvalid(p -> p.getRules().setHighAmountPoints(-1), "rules.highAmountPoints");
        assertInvalid(p -> p.getRules().setHighAmountPoints(101), "rules.highAmountPoints");
        assertInvalid(p -> p.getRules().setCrossBorderPoints(-1), "rules.crossBorderPoints");
        assertInvalid(p -> p.getRules().setCrossBorderPoints(101), "rules.crossBorderPoints");
        assertInvalid(p -> p.getRules().setNewCustomerAmountThresholdMinor(0),
                "rules.newCustomerAmountThresholdMinor");
        assertInvalid(p -> p.getRules().setNewCustomerPoints(-1), "rules.newCustomerPoints");
        assertInvalid(p -> p.getRules().setNewCustomerPoints(101), "rules.newCustomerPoints");
        assertInvalid(p -> p.getRules().setVelocityPriorCountThreshold(0), "rules.velocityPriorCountThreshold");
        assertInvalid(p -> p.getRules().setVelocityPoints(-1), "rules.velocityPoints");
        assertInvalid(p -> p.getRules().setVelocityPoints(101), "rules.velocityPoints");
        assertInvalid(p -> p.getRules().setPriorDeclineCountThreshold(0), "rules.priorDeclineCountThreshold");
        assertInvalid(p -> p.getRules().setPriorDeclinePoints(-1), "rules.priorDeclinePoints");
        assertInvalid(p -> p.getRules().setPriorDeclinePoints(101), "rules.priorDeclinePoints");
        assertInvalid(p -> p.getRules().setReviewThreshold(0), "rules.reviewThreshold");
        assertInvalid(p -> p.getRules().setReviewThreshold(101), "rules.reviewThreshold");
        assertInvalid(p -> p.getRules().setDeclineThreshold(0), "rules.declineThreshold");
        assertInvalid(p -> p.getRules().setDeclineThreshold(101), "rules.declineThreshold");
    }

    @Test
    void rejectsUnorderedThresholds() {
        Set<ConstraintViolation<RiskProperties>> violations = validate(p -> {
            p.getRules().setReviewThreshold(80);
            p.getRules().setDeclineThreshold(70);
        });

        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).contains("thresholdsOrdered");
        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .contains("reviewThreshold must be less than or equal to declineThreshold");
        assertThat(validate(p -> p.getRules().setReviewThreshold(70))).isEmpty();
    }

    @Test
    void rejectsNullZeroOrNegativeWindows() {
        assertInvalid(p -> p.getRules().setVelocityWindow(null), "rules.velocityWindow");
        assertInvalid(p -> p.getRules().setVelocityWindow(Duration.ZERO), "windowsPositive");
        assertInvalid(p -> p.getRules().setVelocityWindow(Duration.ofSeconds(-1)), "windowsPositive");
        assertInvalid(p -> p.getRules().setPriorDeclineWindow(null), "rules.priorDeclineWindow");
        assertInvalid(p -> p.getRules().setPriorDeclineWindow(Duration.ZERO), "windowsPositive");
        assertInvalid(p -> p.getRules().setPriorDeclineWindow(Duration.ofMinutes(-5)), "windowsPositive");
        assertThat(validate(p -> p.getRules().setVelocityWindow(Duration.ofMinutes(1)))).isEmpty();
    }
}
