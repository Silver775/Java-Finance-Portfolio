package com.finportfolio.finroute.model;

import java.util.Locale;

/** Formats integer minor units as decimal text with two fractional digits. */
public final class Money {

    private Money() {
    }

    public static String format(long minorUnits) {
        long absolute = Math.abs(minorUnits);
        String sign = minorUnits < 0 ? "-" : "";
        return sign + (absolute / 100) + "." + String.format(Locale.ROOT, "%02d", absolute % 100);
    }
}
