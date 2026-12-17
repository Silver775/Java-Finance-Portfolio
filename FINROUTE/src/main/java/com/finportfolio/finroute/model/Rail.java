package com.finportfolio.finroute.model;

/**
 * A fictional payment rail with its tariff schedule and limits.
 *
 * <p>All monetary values are integer minor units. {@code dailyCapacityMinor == 0}
 * means unlimited capacity.
 */
public record Rail(
        String id,
        String name,
        String currency,
        long fixedFeeMinor,
        int variableBps,
        long minFeeMinor,
        long maxFeeMinor,
        long minAmountMinor,
        long maxAmountMinor,
        long dailyCapacityMinor,
        int settlementMinutes,
        boolean active) {
}
