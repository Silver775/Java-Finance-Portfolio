package com.finportfolio.finroute.report;

import java.util.List;
import java.util.Map;

/** JSON serialization shapes for routing reports. */
public final class JsonReportModel {

    private JsonReportModel() {
    }

    public record JsonReport(
            List<JsonRoute> routes,
            List<JsonReject> rejects,
            List<JsonRailUsage> railUsage,
            JsonSummary summary) {
    }

    public record JsonRoute(
            int line,
            String instructionId,
            String clientId,
            String currency,
            long amountMinor,
            int priority,
            String railId,
            long feeMinor,
            int settlementMinutes) {
    }

    public record JsonReject(int line, String instructionId, String reason) {
    }

    public record JsonRailUsage(
            String railId,
            String currency,
            int routedCount,
            long amountMinor,
            long feeMinor,
            Long remainingCapacityMinor) {
    }

    public record JsonCurrencyTotal(int routedCount, long amountMinor, long feeMinor) {
    }

    public record JsonSummary(
            int routedCount,
            int rejectedCount,
            Map<String, JsonCurrencyTotal> totalsByCurrency) {
    }
}
