package com.finportfolio.finroute.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finportfolio.finroute.TestFixtures;
import com.finportfolio.finroute.model.CurrencyTotal;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.Rail;
import com.finportfolio.finroute.model.RailCatalog;
import com.finportfolio.finroute.model.RailUsage;
import com.finportfolio.finroute.model.RejectReason;
import com.finportfolio.finroute.model.RejectedInstruction;
import com.finportfolio.finroute.model.RouteDecision;
import com.finportfolio.finroute.model.RoutingReport;
import java.util.List;
import org.junit.jupiter.api.Test;

class RoutingEngineTest {

    private final RoutingEngine engine = new RoutingEngine();

    @Test
    void selectsCheapestRailAndReportsUsageAndSummary() {
        Rail cheap = TestFixtures.rail("ALPHA", "EUR", 5, 0, 5, 100, 100, 100_000, 5000, 1, true);
        Rail expensive = TestFixtures.rail("BETA", "EUR", 20, 0, 20, 100, 100, 100_000, 0, 1, true);

        RoutingReport report = engine.route(new RailCatalog(List.of(expensive, cheap)),
                TestFixtures.batch(TestFixtures.instruction(2, "INS-1", "CLI-1", "EUR", 2500, 1)));

        assertThat(report.routes()).hasSize(1);
        RouteDecision decision = report.routes().get(0);
        assertThat(decision.rail().id()).isEqualTo("ALPHA");
        assertThat(decision.feeMinor()).isEqualTo(5);
        assertThat(report.rejects()).isEmpty();
        assertThat(report.railUsage()).containsExactly(
                new RailUsage("ALPHA", "Rail ALPHA", "EUR", 1, 2500, 5, 2500L));
        assertThat(report.summary().routedCount()).isEqualTo(1);
        assertThat(report.summary().rejectedCount()).isZero();
        assertThat(report.summary().totalsByCurrency()).containsExactly(new CurrencyTotal("EUR", 1, 2500, 5));
    }

    @Test
    void breaksFeeTiesBySettlementThenRailId() {
        Rail slow = TestFixtures.rail("A-SLOW", "USD", 120, 0, 120, 120, 1, 1_000_000, 0, 720, true);
        Rail fastZ = TestFixtures.rail("Z-FAST", "USD", 120, 0, 120, 120, 1, 1_000_000, 0, 30, true);
        Rail fastA = TestFixtures.rail("B-FAST", "USD", 120, 0, 120, 120, 1, 1_000_000, 0, 30, true);

        RoutingReport settlementTie = engine.route(new RailCatalog(List.of(slow, fastZ)),
                TestFixtures.batch(TestFixtures.instruction(2, "INS-1", "CLI-1", "USD", 1000, 1)));
        RoutingReport idTie = engine.route(new RailCatalog(List.of(fastZ, fastA)),
                TestFixtures.batch(TestFixtures.instruction(2, "INS-1", "CLI-1", "USD", 1000, 1)));

        assertThat(settlementTie.routes().get(0).rail().id()).isEqualTo("Z-FAST");
        assertThat(idTie.routes().get(0).rail().id()).isEqualTo("B-FAST");
    }

    @Test
    void ignoresInactiveRailsOtherCurrenciesAndAmountsOutsideLimits() {
        Rail inactive = TestFixtures.rail("AAA-OFF", "EUR", 1, 0, 1, 1, 1, 1_000_000, 0, 1, false);
        Rail otherCurrency = TestFixtures.rail("BBB-GBP", "GBP", 1, 0, 1, 1, 1, 1_000_000, 0, 1, true);
        Rail tooLow = TestFixtures.rail("CCC-HIGH", "EUR", 1, 0, 1, 1, 10_000, 1_000_000, 0, 1, true);
        Rail tooHigh = TestFixtures.rail("DDD-LOW", "EUR", 1, 0, 1, 1, 1, 50, 0, 1, true);
        Rail usable = TestFixtures.rail("EEE-OK", "EUR", 50, 0, 50, 50, 100, 10_000, 0, 1, true);

        RoutingReport report = engine.route(
                new RailCatalog(List.of(inactive, otherCurrency, tooLow, tooHigh, usable)),
                TestFixtures.batch(
                        TestFixtures.instruction(2, "INS-LOW", "CLI-1", "EUR", 100, 1),
                        TestFixtures.instruction(3, "INS-HIGH", "CLI-1", "EUR", 5000, 1),
                        TestFixtures.instruction(4, "INS-MISS", "CLI-1", "JPY", 5000, 1)));

        assertThat(report.routes()).extracting(r -> r.instruction().instructionId() + ":" + r.rail().id())
                .containsExactly("INS-HIGH:EEE-OK", "INS-LOW:EEE-OK");
        assertThat(report.rejects()).containsExactly(
                new RejectedInstruction(4, "INS-MISS", RejectReason.NO_ELIGIBLE_RAIL));
        assertThat(report.railUsage()).extracting(RailUsage::railId).containsExactly("EEE-OK");
    }

    @Test
    void processesByPriorityThenInstructionIdAndConsumesCapacityInThatOrder() {
        Rail limited = TestFixtures.rail("LIMITED", "EUR", 1, 0, 1, 1, 100, 10_000, 5000, 1, true);
        Rail fallback = TestFixtures.rail("FALLBACK", "EUR", 90, 0, 90, 90, 100, 10_000, 0, 1, true);

        RoutingReport report = engine.route(new RailCatalog(List.of(limited, fallback)),
                TestFixtures.batch(
                        TestFixtures.instruction(2, "INS-B", "CLI-1", "EUR", 2500, 2),
                        TestFixtures.instruction(3, "INS-A", "CLI-2", "EUR", 3000, 1),
                        TestFixtures.instruction(4, "INS-C", "CLI-3", "EUR", 1000, 2)));

        assertThat(report.routes()).extracting(r -> r.instruction().instructionId() + ":" + r.rail().id())
                .containsExactly("INS-A:LIMITED", "INS-B:FALLBACK", "INS-C:LIMITED");
        assertThat(report.railUsage()).containsExactly(
                new RailUsage("FALLBACK", "Rail FALLBACK", "EUR", 1, 2500, 90, null),
                new RailUsage("LIMITED", "Rail LIMITED", "EUR", 2, 4000, 2, 1000L));
    }

    @Test
    void rejectsWhenCapacityIsExhausted() {
        Rail limited = TestFixtures.rail("LIMITED", "EUR", 1, 0, 1, 1, 100, 10_000, 1000, 1, true);

        RoutingReport report = engine.route(new RailCatalog(List.of(limited)),
                TestFixtures.batch(
                        TestFixtures.instruction(2, "INS-1", "CLI-1", "EUR", 1000, 1),
                        TestFixtures.instruction(3, "INS-2", "CLI-1", "EUR", 100, 2)));

        assertThat(report.routes()).hasSize(1);
        assertThat(report.rejects()).containsExactly(
                new RejectedInstruction(3, "INS-2", RejectReason.NO_ELIGIBLE_RAIL));
        assertThat(report.railUsage().get(0).remainingCapacityMinor()).isZero();
        assertThat(report.summary().routedCount()).isEqualTo(1);
        assertThat(report.summary().rejectedCount()).isEqualTo(1);
    }

    @Test
    void keepsEarlierRejectsAndSortsAllRejectsByLine() {
        Rail eur = TestFixtures.rail("EUR-RAIL", "EUR", 5, 0, 5, 5, 100, 10_000, 0, 1, true);
        InstructionBatch batch = new InstructionBatch(
                List.of(
                        TestFixtures.instruction(3, "INS-OK", "CLI-1", "EUR", 1000, 1),
                        TestFixtures.instruction(5, "INS-NORAIL", "CLI-1", "JPY", 1000, 1)),
                List.of(
                        new RejectedInstruction(6, "INS-DUP", RejectReason.DUPLICATE_INSTRUCTION_ID),
                        new RejectedInstruction(2, "INS-BAD", RejectReason.INVALID_AMOUNT)));

        RoutingReport report = engine.route(new RailCatalog(List.of(eur)), batch);

        assertThat(report.rejects()).extracting(RejectedInstruction::line).containsExactly(2, 5, 6);
        assertThat(report.summary().routedCount()).isEqualTo(1);
        assertThat(report.summary().rejectedCount()).isEqualTo(3);
    }

    @Test
    void aggregatesMultipleCurrenciesInSortedOrder() {
        Rail eur = TestFixtures.rail("EUR-RAIL", "EUR", 5, 0, 5, 5, 100, 10_000, 0, 1, true);
        Rail gbp = TestFixtures.rail("GBP-RAIL", "GBP", 7, 0, 7, 7, 100, 10_000, 0, 1, true);
        Rail usd = TestFixtures.rail("USD-RAIL", "USD", 9, 0, 9, 9, 100, 10_000, 0, 1, true);

        RoutingReport report = engine.route(new RailCatalog(List.of(usd, eur, gbp)),
                TestFixtures.batch(
                        TestFixtures.instruction(2, "INS-1", "CLI-1", "USD", 100, 1),
                        TestFixtures.instruction(3, "INS-2", "CLI-1", "EUR", 200, 1),
                        TestFixtures.instruction(4, "INS-3", "CLI-1", "USD", 300, 1),
                        TestFixtures.instruction(5, "INS-4", "CLI-1", "GBP", 400, 1)));

        assertThat(report.summary().totalsByCurrency()).containsExactly(
                new CurrencyTotal("EUR", 1, 200, 5),
                new CurrencyTotal("GBP", 1, 400, 7),
                new CurrencyTotal("USD", 2, 400, 18));
        assertThat(report.railUsage()).extracting(RailUsage::railId)
                .containsExactly("EUR-RAIL", "GBP-RAIL", "USD-RAIL");
    }

    @Test
    void returnsEmptyReportForEmptyInput() {
        Rail eur = TestFixtures.rail("EUR-RAIL", "EUR", 5, 0, 5, 5, 100, 10_000, 0, 1, true);

        RoutingReport report = engine.route(new RailCatalog(List.of(eur)),
                new InstructionBatch(List.of(), List.of()));

        assertThat(report.routes()).isEmpty();
        assertThat(report.rejects()).isEmpty();
        assertThat(report.railUsage()).isEmpty();
        assertThat(report.summary().routedCount()).isZero();
        assertThat(report.summary().rejectedCount()).isZero();
        assertThat(report.summary().totalsByCurrency()).isEmpty();
    }
}
