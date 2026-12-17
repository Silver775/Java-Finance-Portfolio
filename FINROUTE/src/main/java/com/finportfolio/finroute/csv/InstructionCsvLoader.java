package com.finportfolio.finroute.csv;

import com.finportfolio.finroute.model.Instruction;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.RejectReason;
import com.finportfolio.finroute.model.RejectedInstruction;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVRecord;

/** Parses the instructions CSV and rejects invalid rows with stable reason codes. */
public final class InstructionCsvLoader {

    public static final List<String> HEADER = List.of(
            "instruction_id", "client_id", "currency", "amount_minor", "priority");

    private static final String LABEL = "instructions file";
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final long MAX_UNITS = 1_000_000_000_000L;

    private InstructionCsvLoader() {
    }

    public static InstructionBatch load(Path path) {
        List<CSVRecord> records = CsvReaderSupport.readRecords(path, HEADER, LABEL);
        List<Instruction> valid = new ArrayList<>();
        List<RejectedInstruction> rejected = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (CSVRecord record : records) {
            int line = Math.toIntExact(record.getRecordNumber()) + 1;
            if (record.size() != HEADER.size()) {
                String rawId = record.size() >= 1 ? record.get(0) : "";
                rejected.add(new RejectedInstruction(line, rawId, RejectReason.INVALID_COLUMNS));
                continue;
            }
            String instructionId = record.get("instruction_id");
            if (!IDENTIFIER.matcher(instructionId).matches()) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.INVALID_INSTRUCTION_ID));
                continue;
            }
            String clientId = record.get("client_id");
            if (!IDENTIFIER.matcher(clientId).matches()) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.INVALID_CLIENT_ID));
                continue;
            }
            String currency = record.get("currency");
            if (!CURRENCY.matcher(currency).matches()) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.INVALID_CURRENCY));
                continue;
            }
            long amountMinor = parseLongOrInvalid(record.get("amount_minor"));
            if (amountMinor <= 0 || amountMinor > MAX_UNITS) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.INVALID_AMOUNT));
                continue;
            }
            int priority = parseIntOrInvalid(record.get("priority"));
            if (priority < 1 || priority > 9) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.INVALID_PRIORITY));
                continue;
            }
            if (!seenIds.add(instructionId)) {
                rejected.add(new RejectedInstruction(line, instructionId, RejectReason.DUPLICATE_INSTRUCTION_ID));
                continue;
            }
            valid.add(new Instruction(line, instructionId, clientId, currency, amountMinor, priority));
        }
        return new InstructionBatch(valid, rejected);
    }

    private static long parseLongOrInvalid(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static int parseIntOrInvalid(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
