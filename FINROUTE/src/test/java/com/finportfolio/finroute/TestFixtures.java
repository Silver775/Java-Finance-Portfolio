package com.finportfolio.finroute;

import com.finportfolio.finroute.csv.InstructionCsvLoader;
import com.finportfolio.finroute.csv.RailCsvLoader;
import com.finportfolio.finroute.model.Instruction;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.Rail;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Shared builders for FINROUTE tests. */
public final class TestFixtures {

    public static final String RAIL_HEADER = String.join(",", RailCsvLoader.HEADER);
    public static final String INSTRUCTION_HEADER = String.join(",", InstructionCsvLoader.HEADER);

    private TestFixtures() {
    }

    public static Rail rail(String id, String currency, long feeMinor, int settlementMinutes) {
        return new Rail(id, "Rail " + id, currency, feeMinor, 0, feeMinor, feeMinor,
                1, 1_000_000_000L, 0, settlementMinutes, true);
    }

    public static Rail rail(String id, String currency, long fixedFee, int bps, long minFee, long maxFee,
            long minAmount, long maxAmount, long capacity, int settlementMinutes, boolean active) {
        return new Rail(id, "Rail " + id, currency, fixedFee, bps, minFee, maxFee,
                minAmount, maxAmount, capacity, settlementMinutes, active);
    }

    public static Instruction instruction(int line, String id, String clientId, String currency,
            long amountMinor, int priority) {
        return new Instruction(line, id, clientId, currency, amountMinor, priority);
    }

    public static InstructionBatch batch(Instruction... valid) {
        return new InstructionBatch(List.of(valid), List.of());
    }

    public static Path write(Path directory, String name, String content) {
        try {
            Path path = directory.resolve(name);
            Files.writeString(path, content, StandardCharsets.UTF_8);
            return path;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static String validRailRow() {
        return "EU-TEST,EU Test,EUR,5,10,5,100,100,200000,5000,1,true";
    }

    public static String railRowWithField(int index, String value) {
        String[] fields = validRailRow().split(",", -1);
        fields[index] = value;
        return String.join(",", fields);
    }

    public static String instructionRow(String instructionId, String clientId, String currency,
            String amountMinor, String priority) {
        return String.join(",", Arrays.asList(instructionId, clientId, currency, amountMinor, priority));
    }
}
