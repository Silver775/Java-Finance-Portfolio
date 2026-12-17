package com.finportfolio.finroute.model;

/** An instruction row that could not be routed, with its stable reason. */
public record RejectedInstruction(int line, String instructionId, RejectReason reason) {
}
