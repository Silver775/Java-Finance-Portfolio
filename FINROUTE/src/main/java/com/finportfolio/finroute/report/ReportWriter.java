package com.finportfolio.finroute.report;

import com.finportfolio.finroute.error.FinRouteException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes rendered reports as UTF-8 without altering {@code \n} line endings. */
public final class ReportWriter {

    private ReportWriter() {
    }

    public static void write(Path output, String content) {
        try {
            Path absolute = output.toAbsolutePath();
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(absolute, content, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new FinRouteException("cannot write report: " + output + " (" + ex.getMessage() + ")", ex);
        }
    }
}
