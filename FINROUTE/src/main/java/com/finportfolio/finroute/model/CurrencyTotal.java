package com.finportfolio.finroute.model;

/** Routed count, amount and fees for one currency. */
public record CurrencyTotal(String currency, int routedCount, long amountMinor, long feeMinor) {
}
