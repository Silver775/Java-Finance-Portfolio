package com.finportfolio.finroute.model;

/** Stable reason codes for rejected instructions. */
public enum RejectReason {
    INVALID_COLUMNS,
    INVALID_INSTRUCTION_ID,
    INVALID_CLIENT_ID,
    INVALID_CURRENCY,
    INVALID_AMOUNT,
    INVALID_PRIORITY,
    DUPLICATE_INSTRUCTION_ID,
    NO_ELIGIBLE_RAIL
}
