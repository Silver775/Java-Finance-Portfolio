package com.finportfolio.finroute.csv;

import com.finportfolio.finroute.error.FinRouteException;
import com.finportfolio.finroute.model.Rail;
import com.finportfolio.finroute.model.RailCatalog;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVRecord;

/** Loads and strictly validates the rail tariff CSV. Any invalid row is fatal. */
public final class RailCsvLoader {

    public static final List<String> HEADER = List.of(
            "rail_id", "name", "currency", "fixed_fee_minor", "variable_fee_bps",
            "min_fee_minor", "max_fee_minor", "min_amount_minor", "max_amount_minor",
            "daily_capacity_minor", "settlement_minutes", "active");

    private static final String LABEL = "rails file";
    private static final Pattern RAIL_ID = Pattern.compile("^[A-Z][A-Z0-9-]{1,23}$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final long MAX_UNITS = 1_000_000_000_000L;
    private static final long MAX_CAPACITY = 1_000_000_000_000_000L;
    private static final int MAX_SETTLEMENT_MINUTES = 10_080;

    private RailCsvLoader() {
    }

    public static RailCatalog load(Path path) {
        List<CSVRecord> records = CsvReaderSupport.readRecords(path, HEADER, LABEL);
        List<Rail> rails = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (CSVRecord record : records) {
            int line = Math.toIntExact(record.getRecordNumber()) + 1;
            if (record.size() != HEADER.size()) {
                throw invalid(line, "expected " + HEADER.size() + " columns but found " + record.size());
            }
            String railId = record.get("rail_id");
            if (!RAIL_ID.matcher(railId).matches()) {
                throw invalid(line, "rail_id must match " + RAIL_ID.pattern());
            }
            if (!seenIds.add(railId)) {
                throw invalid(line, "duplicate rail_id " + railId);
            }
            String name = record.get("name");
            if (name.isBlank() || name.length() > 60) {
                throw invalid(line, "name must be 1-60 characters");
            }
            String currency = record.get("currency");
            if (!CURRENCY.matcher(currency).matches()) {
                throw invalid(line, "currency must be 3 uppercase letters");
            }
            long fixedFee = parseLong(record, line, "fixed_fee_minor");
            int variableBps = parseInt(record, line, "variable_fee_bps");
            long minFee = parseLong(record, line, "min_fee_minor");
            long maxFee = parseLong(record, line, "max_fee_minor");
            long minAmount = parseLong(record, line, "min_amount_minor");
            long maxAmount = parseLong(record, line, "max_amount_minor");
            long capacity = parseLong(record, line, "daily_capacity_minor");
            int settlement = parseInt(record, line, "settlement_minutes");
            boolean active = parseActive(record.get("active"), line);
            validateRanges(line, fixedFee, variableBps, minFee, maxFee,
                    minAmount, maxAmount, capacity, settlement);
            rails.add(new Rail(railId, name, currency, fixedFee, variableBps, minFee, maxFee,
                    minAmount, maxAmount, capacity, settlement, active));
        }
        return new RailCatalog(rails);
    }

    private static boolean parseActive(String raw, int line) {
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw invalid(line, "active must be true or false");
    }

    private static void validateRanges(int line, long fixedFee, int variableBps, long minFee,
            long maxFee, long minAmount, long maxAmount, long capacity, int settlement) {
        if (fixedFee < 0 || fixedFee > MAX_UNITS) {
            throw invalid(line, "fixed_fee_minor must be between 0 and " + MAX_UNITS);
        }
        if (variableBps < 0 || variableBps > 10_000) {
            throw invalid(line, "variable_fee_bps must be between 0 and 10000");
        }
        if (minFee < 0 || minFee > MAX_UNITS) {
            throw invalid(line, "min_fee_minor must be between 0 and " + MAX_UNITS);
        }
        if (maxFee < minFee || maxFee > MAX_UNITS) {
            throw invalid(line, "max_fee_minor must be >= min_fee_minor and <= " + MAX_UNITS);
        }
        if (minAmount < 1 || minAmount > MAX_UNITS) {
            throw invalid(line, "min_amount_minor must be between 1 and " + MAX_UNITS);
        }
        if (maxAmount < minAmount || maxAmount > MAX_UNITS) {
            throw invalid(line, "max_amount_minor must be >= min_amount_minor and <= " + MAX_UNITS);
        }
        if (capacity < 0 || capacity > MAX_CAPACITY) {
            throw invalid(line, "daily_capacity_minor must be between 0 and " + MAX_CAPACITY);
        }
        if (settlement < 0 || settlement > MAX_SETTLEMENT_MINUTES) {
            throw invalid(line, "settlement_minutes must be between 0 and " + MAX_SETTLEMENT_MINUTES);
        }
    }

    private static long parseLong(CSVRecord record, int line, String field) {
        try {
            return Long.parseLong(record.get(field));
        } catch (NumberFormatException ex) {
            throw invalid(line, field + " must be an integer");
        }
    }

    private static int parseInt(CSVRecord record, int line, String field) {
        try {
            return Integer.parseInt(record.get(field));
        } catch (NumberFormatException ex) {
            throw invalid(line, field + " must be an integer");
        }
    }

    private static FinRouteException invalid(int line, String message) {
        return new FinRouteException("invalid rails file: line " + line + ": " + message);
    }
}
