package com.finportfolio.finroute.cli;

import com.finportfolio.finroute.FinRouteApplication;
import com.finportfolio.finroute.csv.InstructionCsvLoader;
import com.finportfolio.finroute.csv.RailCsvLoader;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.RailCatalog;
import com.finportfolio.finroute.model.RoutingReport;
import com.finportfolio.finroute.report.JsonReportFormatter;
import com.finportfolio.finroute.report.ReportWriter;
import com.finportfolio.finroute.report.TextReportFormatter;
import com.finportfolio.finroute.service.RoutingEngine;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code finroute} command: reads two CSV files, routes instructions and renders a report. */
@Command(
        name = "finroute",
        mixinStandardHelpOptions = true,
        version = "finroute 1.0.0",
        sortOptions = false,
        description = "Routes fictional payment instructions to the cheapest eligible rail.")
public final class RouteCommand implements Callable<Integer> {

    private final PrintWriter out;

    public RouteCommand(PrintWriter out) {
        this.out = out;
    }

    @Option(names = "--rails", required = true, paramLabel = "CSV",
            description = "Rail tariff CSV file.")
    private Path railsFile;

    @Option(names = "--instructions", required = true, paramLabel = "CSV",
            description = "Payment instructions CSV file.")
    private Path instructionsFile;

    @Option(names = "--format", defaultValue = "text", paramLabel = "text|json",
            converter = OutputFormat.Converter.class,
            description = "Report format: text or json (default: text).")
    private OutputFormat format;

    @Option(names = "--output", paramLabel = "FILE",
            description = "Write the report to FILE (UTF-8, LF) instead of standard output.")
    private Path outputFile;

    @Option(names = "--fail-on", defaultValue = "rejects", paramLabel = "rejects|never",
            converter = FailOn.Converter.class,
            description = "Exit-code policy: rejects (default, exit 4 on rejects) or never.")
    private FailOn failOn;

    @Override
    public Integer call() {
        RailCatalog catalog = RailCsvLoader.load(railsFile);
        InstructionBatch batch = InstructionCsvLoader.load(instructionsFile);
        RoutingReport report = new RoutingEngine().route(catalog, batch);
        String rendered = format == OutputFormat.JSON
                ? new JsonReportFormatter().format(report)
                : new TextReportFormatter().format(report);
        if (outputFile != null) {
            ReportWriter.write(outputFile, rendered);
        } else {
            out.print(rendered);
            out.flush();
        }
        boolean rejected = report.summary().rejectedCount() > 0;
        return failOn == FailOn.REJECTS && rejected
                ? FinRouteApplication.EXIT_REJECTS
                : FinRouteApplication.EXIT_OK;
    }
}
