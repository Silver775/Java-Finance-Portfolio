package com.finportfolio.finroute.model;

/** Routing decision for one instruction: selected rail and fee in minor units. */
public record RouteDecision(Instruction instruction, Rail rail, long feeMinor) {
}
