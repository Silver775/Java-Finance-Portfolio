package com.finportfolio.finroute.service;

import com.finportfolio.finroute.model.Rail;

/** Pure fee calculation for one rail and amount, using integer minor units only. */
public final class FeeCalculator {

    private static final long BPS_DENOMINATOR = 10_000L;
    private static final long ROUNDING_HALF = BPS_DENOMINATOR / 2;

    private FeeCalculator() {
    }

    /**
     * Returns {@code clamp(fixed + round_half_up(amount * bps / 10000), minFee, maxFee)}.
     */
    public static long calculate(Rail rail, long amountMinor) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("amountMinor must be positive");
        }
        long variable = (Math.multiplyExact(amountMinor, rail.variableBps()) + ROUNDING_HALF)
                / BPS_DENOMINATOR;
        long raw = Math.addExact(rail.fixedFeeMinor(), variable);
        long clampedLow = Math.max(raw, rail.minFeeMinor());
        return Math.min(clampedLow, rail.maxFeeMinor());
    }
}
