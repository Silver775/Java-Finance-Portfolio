package com.finportfolio.finroute.csv;

import com.finportfolio.finroute.error.FinRouteException;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/** Shared CSV opening and header validation for FINROUTE input files. */
public final class CsvReaderSupport {

    private CsvReaderSupport() {
    }

    public static List<CSVRecord> readRecords(Path path, List<String> expectedHeader, String fileLabel) {
        if (path == null) {
            throw new FinRouteException(fileLabel + " path is required");
        }
        if (!Files.isRegularFile(path)) {
            throw new FinRouteException(fileLabel + " not found: " + path);
        }
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .get();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
                CSVParser parser = format.parse(reader)) {
            List<String> actualHeader = parser.getHeaderNames();
            if (!actualHeader.equals(expectedHeader)) {
                throw new FinRouteException(fileLabel + ": invalid header; expected "
                        + String.join(",", expectedHeader));
            }
            List<CSVRecord> records = new ArrayList<>();
            for (CSVRecord record : parser) {
                records.add(record);
            }
            return records;
        } catch (IOException | UncheckedIOException ex) {
            throw new FinRouteException("cannot read " + fileLabel + ": " + path
                    + " (" + ex.getMessage() + ")", ex);
        } catch (IllegalArgumentException ex) {
            throw new FinRouteException("invalid CSV in " + fileLabel + ": " + path
                    + " (" + ex.getMessage() + ")", ex);
        }
    }
}
