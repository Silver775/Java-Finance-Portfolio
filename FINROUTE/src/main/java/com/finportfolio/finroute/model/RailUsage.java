package com.finportfolio.finroute.model;

/** Accumulated usage of a rail that routed at least one instruction. */
public record RailUsage(
        String railId,
        String railName,
        String currency,
        int routedCount,
        long amountMinor,
        long feeMinor,
        Long remainingCapacityMinor) {
}
