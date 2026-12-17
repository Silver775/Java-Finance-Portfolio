package com.finportfolio.finroute.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finportfolio.finroute.model.Instruction;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.Money;
import com.finportfolio.finroute.model.Rail;
import com.finportfolio.finroute.model.RailCatalog;
import com.finportfolio.finroute.model.RoutingReport;
import com.finportfolio.finroute.service.RoutingEngine;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportFormatterTest {

    private final RoutingEngine engine = new RoutingEngine();

    private RoutingReport sampleReport() {
        Rail eur = new Rail("EU-INSTANT", "EU Instant", "EUR", 5, 10, 5, 100,
                100, 200_000, 500_000, 1, true);
        Rail usd = new Rail("US-WIRE", "US Wire", "USD", 120, 0, 120, 120,
                100, 99_999_999, 0, 30, true);
        InstructionBatch batch = new InstructionBatch(
                List.of(
                        new Instruction(2, "INS-1001", "CLI-001", "EUR", 2500, 1),
                        new Instruction(3, "INS-1002", "CLI-002", "USD", 50_000, 2),
                        new Instruction(4, "INS-1003", "CLI-003", "EUR", 150_000, 1)),
                List.of());
        return engine.route(new RailCatalog(List.of(eur, usd)), batch);
    }

    @Test
    void formatsTextReportWithAllSections() {
        String text = new TextReportFormatter().format(sampleReport());

        assertThat(text).startsWith("FINROUTE routing report\n=======================\n");
        assertThat(text).contains("Routed payments (3):\n");
        assertThat(text).contains("1   2    INS-1001          CLI-001      EUR      25.00       EU-INSTANT   "
                + "0.08      1 min\n");
        assertThat(text).contains("2   4    INS-1003          CLI-003      EUR      1500.00     EU-INSTANT   "
                + "1.00      1 min\n");
        assertThat(text).contains("3   3    INS-1002          CLI-002      USD      500.00      US-WIRE      "
                + "1.20      30 min\n");
        assertThat(text).contains("Rejected instructions (0):\n  (none)\n");
        assertThat(text).contains("Rail usage (2):\n");
        assertThat(text).contains("EU-INSTANT   EUR      2      1525.00     1.08       3475.00\n");
        assertThat(text).contains("US-WIRE      USD      1      500.00      1.20       unlimited\n");
        assertThat(text).contains("Totals by currency:\n");
        assertThat(text).contains("EUR routed=2 amount=1525.00 fees=1.08\n");
        assertThat(text).contains("USD routed=1 amount=500.00 fees=1.20\n");
        assertThat(text).endsWith("Summary: routed=3, rejected=0\n");
        assertThat(text).doesNotContain("\r");
    }

    @Test
    void formatsTextReportForEmptyResult() {
        RoutingReport empty = new RoutingReport(List.of(), List.of(), List.of(),
                new com.finportfolio.finroute.model.RoutingSummary(0, 0, List.of()));

        String text = new TextReportFormatter().format(empty);

        assertThat(text).contains("Routed payments (0):\n  (none)\n");
        assertThat(text).contains("Rejected instructions (0):\n  (none)\n");
        assertThat(text).contains("Rail usage (0):\n  (none)\n");
        assertThat(text).contains("Totals by currency:\n  (none)\n");
        assertThat(text).endsWith("Summary: routed=0, rejected=0\n");
    }

    @Test
    void formatsRejectedSectionInTextReport() {
        RoutingReport report = new RoutingReport(List.of(), List.of(),
                List.of(), new com.finportfolio.finroute.model.RoutingSummary(0, 1, List.of()));
        var rejected = new com.finportfolio.finroute.model.RejectedInstruction(
                5, "INS-9", com.finportfolio.finroute.model.RejectReason.INVALID_AMOUNT);
        RoutingReport withReject = new RoutingReport(List.of(), List.of(rejected),
                List.of(), report.summary());

        String text = new TextReportFormatter().format(withReject);

        assertThat(text).contains("Rejected instructions (1):\nLine Instruction       Reason\n");
        assertThat(text).contains("5    INS-9             INVALID_AMOUNT\n");
    }

    @Test
    void formatsJsonReportWithStableShape() throws Exception {
        String json = new JsonReportFormatter().format(sampleReport());

        assertThat(json).endsWith("\n").doesNotContain("\r");
        JsonNode root = new ObjectMapper().readTree(json);
        java.util.List<String> names = new java.util.ArrayList<>();
        root.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactly("routes", "rejects", "railUsage", "summary");
        assertThat(root.get("routes")).hasSize(3);
        JsonNode firstRoute = root.get("routes").get(0);
        assertThat(firstRoute.get("line").asInt()).isEqualTo(2);
        assertThat(firstRoute.get("instructionId").asText()).isEqualTo("INS-1001");
        assertThat(firstRoute.get("clientId").asText()).isEqualTo("CLI-001");
        assertThat(firstRoute.get("currency").asText()).isEqualTo("EUR");
        assertThat(firstRoute.get("amountMinor").asLong()).isEqualTo(2500L);
        assertThat(firstRoute.get("priority").asInt()).isEqualTo(1);
        assertThat(firstRoute.get("railId").asText()).isEqualTo("EU-INSTANT");
        assertThat(firstRoute.get("feeMinor").asLong()).isEqualTo(8L);
        assertThat(firstRoute.get("settlementMinutes").asInt()).isEqualTo(1);
        JsonNode secondRoute = root.get("routes").get(1);
        assertThat(secondRoute.get("instructionId").asText()).isEqualTo("INS-1003");
        assertThat(secondRoute.get("amountMinor").asLong()).isEqualTo(150_000L);
        assertThat(secondRoute.get("feeMinor").asLong()).isEqualTo(100L);
        assertThat(root.get("rejects")).isEmpty();
        JsonNode instant = root.get("railUsage").get(0);
        assertThat(instant.get("railId").asText()).isEqualTo("EU-INSTANT");
        assertThat(instant.get("currency").asText()).isEqualTo("EUR");
        assertThat(instant.get("routedCount").asInt()).isEqualTo(2);
        assertThat(instant.get("amountMinor").asLong()).isEqualTo(152_500L);
        assertThat(instant.get("feeMinor").asLong()).isEqualTo(108L);
        assertThat(instant.get("remainingCapacityMinor").asLong()).isEqualTo(347_500L);
        JsonNode wire = root.get("railUsage").get(1);
        assertThat(wire.get("remainingCapacityMinor").isNull()).isTrue();
        assertThat(root.get("summary").get("routedCount").asInt()).isEqualTo(3);
        assertThat(root.get("summary").get("rejectedCount").asInt()).isZero();
        JsonNode eur = root.get("summary").get("totalsByCurrency").get("EUR");
        assertThat(eur.get("routedCount").asInt()).isEqualTo(2);
        assertThat(eur.get("amountMinor").asLong()).isEqualTo(152_500L);
        assertThat(eur.get("feeMinor").asLong()).isEqualTo(108L);
    }

    @Test
    void formatsJsonReportWithRejects() throws Exception {
        var reject = new com.finportfolio.finroute.model.RejectedInstruction(
                7, "INS-7", com.finportfolio.finroute.model.RejectReason.NO_ELIGIBLE_RAIL);
        RoutingReport report = new RoutingReport(List.of(), List.of(reject), List.of(),
                new com.finportfolio.finroute.model.RoutingSummary(0, 1, List.of()));

        JsonNode root = new ObjectMapper().readTree(new JsonReportFormatter().format(report));

        assertThat(root.get("routes")).isEmpty();
        assertThat(root.get("railUsage")).isEmpty();
        assertThat(root.get("rejects").get(0).get("line").asInt()).isEqualTo(7);
        assertThat(root.get("rejects").get(0).get("instructionId").asText()).isEqualTo("INS-7");
        assertThat(root.get("rejects").get(0).get("reason").asText()).isEqualTo("NO_ELIGIBLE_RAIL");
        assertThat(root.get("summary").get("totalsByCurrency").isEmpty()).isTrue();
    }

    @Test
    void formatsMoneyWithTwoDecimalsAndSign() {
        assertThat(Money.format(0)).isEqualTo("0.00");
        assertThat(Money.format(5)).isEqualTo("0.05");
        assertThat(Money.format(2500)).isEqualTo("25.00");
        assertThat(Money.format(-7)).isEqualTo("-0.07");
        assertThat(Money.format(-1234)).isEqualTo("-12.34");
    }
}
