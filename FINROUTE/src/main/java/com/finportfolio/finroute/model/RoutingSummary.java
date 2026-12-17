package com.finportfolio.finroute.model;

import java.util.List;

/** Totals of a routing run. Per-currency totals are sorted by currency code. */
public record RoutingSummary(
        int routedCount,
        int rejectedCount,
        List<CurrencyTotal> totalsByCurrency) {

    public RoutingSummary {
        totalsByCurrency = List.copyOf(totalsByCurrency);
    }
}
