package com.finportfolio.finroute;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finportfolio.finroute.report.ReportWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FinRouteApplicationTest {

    @TempDir
    private Path tempDir;

    private record Run(int exitCode, String out, String err) {
    }

    private Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int exit = FinRouteApplication.execute(args,
                new PrintWriter(out, true), new PrintWriter(err, true));
        return new Run(exit, out.toString(), err.toString());
    }

    @Test
    void routesSampleDataAndExitsWithRejectsByDefault() {
        Run result = run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv");

        assertThat(result.exitCode()).isEqualTo(4);
        assertThat(result.err()).isEmpty();
        assertThat(result.out()).contains("FINROUTE routing report");
        assertThat(result.out()).contains("Summary: routed=10, rejected=7");
        assertThat(result.out()).contains("1   2    INS-1001");
        assertThat(result.out()).contains("EU-INSTANT   EUR      2      50.00       0.16       0.00");
        assertThat(result.out()).contains("US-ACH       USD      1      200.00      0.18       unlimited");
        assertThat(result.out()).contains("US-WIRE      USD      2      8600.00     2.40       unlimited");
        assertThat(result.out()).contains("16   INS-1004          DUPLICATE_INSTRUCTION_ID");
        assertThat(result.out()).contains("15   INS-1014          NO_ELIGIBLE_RAIL");
        assertThat(result.out()).contains("18                     INVALID_INSTRUCTION_ID");
    }

    @Test
    void failOnNeverReturnsZeroEvenWithRejects() {
        Run result = run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv",
                "--fail-on", "never");

        assertThat(result.exitCode()).isZero();
        assertThat(result.out()).contains("Summary: routed=10, rejected=7");
    }

    @Test
    void writesJsonReportToNestedOutputFile() throws IOException {
        Path output = tempDir.resolve("nested/report.json");

        Run result = run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv",
                "--format", "json", "--output", output.toString(), "--fail-on", "never");

        assertThat(result.exitCode()).isZero();
        assertThat(result.out()).isEmpty();
        String content = Files.readString(output, StandardCharsets.UTF_8);
        assertThat(content).endsWith("\n").doesNotContain("\r");
        JsonNode root = new ObjectMapper().readTree(content);
        assertThat(root.get("routes")).hasSize(10);
        assertThat(root.get("rejects")).hasSize(7);
        assertThat(root.get("summary").get("routedCount").asInt()).isEqualTo(10);
        assertThat(root.get("summary").get("rejectedCount").asInt()).isEqualTo(7);
        assertThat(root.get("summary").get("totalsByCurrency").get("EUR").get("amountMinor").asLong())
                .isEqualTo(817_500L);
        assertThat(root.get("summary").get("totalsByCurrency").get("GBP").get("feeMinor").asLong())
                .isEqualTo(55L);
        assertThat(root.get("summary").get("totalsByCurrency").get("USD").get("routedCount").asInt())
                .isEqualTo(3);
    }

    @Test
    void returnsZeroWhenAllInstructionsAreRouted() throws IOException {
        Path rails = tempDir.resolve("rails.csv");
        Path instructions = tempDir.resolve("instructions.csv");
        Files.writeString(rails, TestFixtures.RAIL_HEADER + "\n" + TestFixtures.validRailRow() + "\n");
        Files.writeString(instructions, TestFixtures.INSTRUCTION_HEADER + "\n"
                + "INS-1,CLI-1,EUR,2500,1\n");

        Run result = run("--rails", rails.toString(), "--instructions", instructions.toString(),
                "--format", "json");

        assertThat(result.exitCode()).isZero();
        assertThat(result.out()).contains("\"routedCount\" : 1").contains("\"rejectedCount\" : 0");
    }

    @Test
    void returnsFatalExitCodeForMissingInputFile() {
        Run result = run("--rails", tempDir.resolve("missing.csv").toString(),
                "--instructions", "data/instructions.csv");

        assertThat(result.exitCode()).isEqualTo(12);
        assertThat(result.out()).isEmpty();
        assertThat(result.err()).startsWith("error: rails file not found:");
    }

    @Test
    void returnsFatalExitCodeForInvalidRailConfiguration() throws IOException {
        Path rails = TestFixtures.write(tempDir, "bad-rails.csv",
                TestFixtures.RAIL_HEADER + "\n" + TestFixtures.railRowWithField(4, "-5") + "\n");

        Run result = run("--rails", rails.toString(), "--instructions", "data/instructions.csv");

        assertThat(result.exitCode()).isEqualTo(12);
        assertThat(result.err()).contains("error: invalid rails file: line 2: variable_fee_bps must be");
    }

    @Test
    void returnsUsageExitCodeForInvalidOptions() {
        assertThat(run("--rails", "data/rails.csv").exitCode()).isEqualTo(2);
        assertThat(run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv",
                "--format", "xml").exitCode()).isEqualTo(2);
        assertThat(run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv",
                "--fail-on", "always").exitCode()).isEqualTo(2);
        assertThat(run("--unknown").exitCode()).isEqualTo(2);
    }

    @Test
    void supportsHelpAndVersionOptions() {
        Run help = run("--help");
        Run version = run("--version");

        assertThat(help.exitCode()).isZero();
        assertThat(help.out()).contains("Usage: finroute").contains("--rails").contains("--fail-on");
        assertThat(version.exitCode()).isZero();
        assertThat(version.out()).contains("finroute 1.0.0");
    }

    @Test
    void returnsFatalExitCodeWhenReportCannotBeWritten() {
        Run result = run("--rails", "data/rails.csv", "--instructions", "data/instructions.csv",
                "--output", tempDir.toString());

        assertThat(result.exitCode()).isEqualTo(12);
        assertThat(result.err()).startsWith("error: cannot write report:");
    }

    @Test
    void reportWriterCreatesParentDirectoriesAndWritesLfContent() throws IOException {
        Path output = tempDir.resolve("a/b/report.txt");

        ReportWriter.write(output, "line1\nline2\n");

        assertThat(Files.readString(output, StandardCharsets.UTF_8)).isEqualTo("line1\nline2\n");
    }
}
