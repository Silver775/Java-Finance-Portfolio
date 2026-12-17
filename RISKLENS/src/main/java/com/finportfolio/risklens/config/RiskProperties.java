package com.finportfolio.risklens.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Externalized rule configuration bound from {@code risklens.*} properties. */
@ConfigurationProperties(prefix = "risklens")
@Validated
public class RiskProperties {

    @NotBlank
    @Size(max = 20)
    private String rulesVersion = "1";

    @Valid
    @NotNull
    private Rules rules = new Rules();

    public String getRulesVersion() {
        return rulesVersion;
    }

    public void setRulesVersion(String rulesVersion) {
        this.rulesVersion = rulesVersion;
    }

    public Rules getRules() {
        return rules;
    }

    public void setRules(Rules rules) {
        this.rules = rules;
    }

    @AssertTrue(message = "reviewThreshold must be less than or equal to declineThreshold")
    public boolean isThresholdsOrdered() {
        return rules == null || rules.getReviewThreshold() <= rules.getDeclineThreshold();
    }

    @AssertTrue(message = "velocityWindow and priorDeclineWindow must be positive durations")
    public boolean isWindowsPositive() {
        if (rules == null) {
            return true;
        }
        return isPositive(rules.getVelocityWindow()) && isPositive(rules.getPriorDeclineWindow());
    }

    private static boolean isPositive(Duration duration) {
        return duration != null && !duration.isZero() && !duration.isNegative();
    }

    /** Tunable rule thresholds, points and windows. */
    public static class Rules {

        @Min(1)
        private long highAmountThresholdMinor = 100_000;

        @Min(0)
        @Max(100)
        private int highAmountPoints = 30;

        @Min(0)
        @Max(100)
        private int crossBorderPoints = 20;

        @Min(1)
        private long newCustomerAmountThresholdMinor = 50_000;

        @Min(0)
        @Max(100)
        private int newCustomerPoints = 25;

        @NotNull
        private Duration velocityWindow = Duration.ofHours(24);

        @Min(1)
        private int velocityPriorCountThreshold = 3;

        @Min(0)
        @Max(100)
        private int velocityPoints = 20;

        @NotNull
        private Duration priorDeclineWindow = Duration.ofHours(24);

        @Min(1)
        private int priorDeclineCountThreshold = 1;

        @Min(0)
        @Max(100)
        private int priorDeclinePoints = 15;

        @Min(1)
        @Max(100)
        private int reviewThreshold = 30;

        @Min(1)
        @Max(100)
        private int declineThreshold = 70;

        public long getHighAmountThresholdMinor() {
            return highAmountThresholdMinor;
        }

        public void setHighAmountThresholdMinor(long highAmountThresholdMinor) {
            this.highAmountThresholdMinor = highAmountThresholdMinor;
        }

        public int getHighAmountPoints() {
            return highAmountPoints;
        }

        public void setHighAmountPoints(int highAmountPoints) {
            this.highAmountPoints = highAmountPoints;
        }

        public int getCrossBorderPoints() {
            return crossBorderPoints;
        }

        public void setCrossBorderPoints(int crossBorderPoints) {
            this.crossBorderPoints = crossBorderPoints;
        }

        public long getNewCustomerAmountThresholdMinor() {
            return newCustomerAmountThresholdMinor;
        }

        public void setNewCustomerAmountThresholdMinor(long newCustomerAmountThresholdMinor) {
            this.newCustomerAmountThresholdMinor = newCustomerAmountThresholdMinor;
        }

        public int getNewCustomerPoints() {
            return newCustomerPoints;
        }

        public void setNewCustomerPoints(int newCustomerPoints) {
            this.newCustomerPoints = newCustomerPoints;
        }

        public Duration getVelocityWindow() {
            return velocityWindow;
        }

        public void setVelocityWindow(Duration velocityWindow) {
            this.velocityWindow = velocityWindow;
        }

        public int getVelocityPriorCountThreshold() {
            return velocityPriorCountThreshold;
        }

        public void setVelocityPriorCountThreshold(int velocityPriorCountThreshold) {
            this.velocityPriorCountThreshold = velocityPriorCountThreshold;
        }

        public int getVelocityPoints() {
            return velocityPoints;
        }

        public void setVelocityPoints(int velocityPoints) {
            this.velocityPoints = velocityPoints;
        }

        public Duration getPriorDeclineWindow() {
            return priorDeclineWindow;
        }

        public void setPriorDeclineWindow(Duration priorDeclineWindow) {
            this.priorDeclineWindow = priorDeclineWindow;
        }

        public int getPriorDeclineCountThreshold() {
            return priorDeclineCountThreshold;
        }

        public void setPriorDeclineCountThreshold(int priorDeclineCountThreshold) {
            this.priorDeclineCountThreshold = priorDeclineCountThreshold;
        }

        public int getPriorDeclinePoints() {
            return priorDeclinePoints;
        }

        public void setPriorDeclinePoints(int priorDeclinePoints) {
            this.priorDeclinePoints = priorDeclinePoints;
        }

        public int getReviewThreshold() {
            return reviewThreshold;
        }

        public void setReviewThreshold(int reviewThreshold) {
            this.reviewThreshold = reviewThreshold;
        }

        public int getDeclineThreshold() {
            return declineThreshold;
        }

        public void setDeclineThreshold(int declineThreshold) {
            this.declineThreshold = declineThreshold;
        }
    }
}
