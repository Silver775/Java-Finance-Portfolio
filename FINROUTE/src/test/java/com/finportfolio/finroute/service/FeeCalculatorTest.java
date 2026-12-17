package com.finportfolio.finroute.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finportfolio.finroute.TestFixtures;
import com.finportfolio.finroute.model.Rail;
import org.junit.jupiter.api.Test;

class FeeCalculatorTest {

    @Test
    void calculatesFixedPlusVariableWithHalfUpRounding() {
        Rail rail = TestFixtures.rail("EU-INSTANT", "EUR", 5, 10, 5, 100, 100, 200_000, 5000, 1, true);

        assertThat(FeeCalculator.calculate(rail, 2500)).isEqualTo(8);
        assertThat(FeeCalculator.calculate(rail, 2499)).isEqualTo(7);
        assertThat(FeeCalculator.calculate(rail, 2000)).isEqualTo(7);
    }

    @Test
    void roundsExactHalfUp() {
        Rail rail = TestFixtures.rail("HALF", "EUR", 0, 5, 0, 1000, 1, 1_000_000, 0, 1, true);

        assertThat(FeeCalculator.calculate(rail, 1000)).isEqualTo(1);
        assertThat(FeeCalculator.calculate(rail, 999)).isZero();
    }

    @Test
    void appliesMinimumAndMaximumFeeClamps() {
        Rail floorRail = TestFixtures.rail("FLOOR", "EUR", 0, 0, 15, 50, 1, 1_000_000, 0, 1, true);
        Rail capRail = TestFixtures.rail("CAP", "EUR", 10, 5000, 0, 500, 1, 1_000_000, 0, 1, true);

        assertThat(FeeCalculator.calculate(floorRail, 10_000)).isEqualTo(15);
        assertThat(FeeCalculator.calculate(capRail, 10_000)).isEqualTo(500);
    }

    @Test
    void zeroBpsUsesFixedFeeOnly() {
        Rail rail = TestFixtures.rail("US-WIRE", "USD", 120, 0, 120, 120, 100, 99_999_999, 0, 30, true);

        assertThat(FeeCalculator.calculate(rail, 123_456)).isEqualTo(120);
    }

    @Test
    void rejectsNonPositiveAmounts() {
        Rail rail = TestFixtures.rail("EU-CORE", "EUR", 25, 1, 25, 200, 100, 5_000_000, 0, 240, true);

        assertThatThrownBy(() -> FeeCalculator.calculate(rail, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amountMinor must be positive");
        assertThatThrownBy(() -> FeeCalculator.calculate(rail, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
