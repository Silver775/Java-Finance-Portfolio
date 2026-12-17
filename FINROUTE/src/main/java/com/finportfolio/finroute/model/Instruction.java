package com.finportfolio.finroute.model;

/** A validated payment instruction. {@code line} is the CSV record position with the header counted as line 1. */
public record Instruction(
        int line,
        String instructionId,
        String clientId,
        String currency,
        long amountMinor,
        int priority) {
}
