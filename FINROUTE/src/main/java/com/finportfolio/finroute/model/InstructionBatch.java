package com.finportfolio.finroute.model;

import java.util.List;

/** Result of parsing an instructions CSV file: valid rows and row-level rejects. */
public record InstructionBatch(List<Instruction> valid, List<RejectedInstruction> rejected) {

    public InstructionBatch {
        valid = List.copyOf(valid);
        rejected = List.copyOf(rejected);
    }
}
