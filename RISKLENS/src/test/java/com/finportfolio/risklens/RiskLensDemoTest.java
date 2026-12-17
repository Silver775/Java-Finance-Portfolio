package com.finportfolio.risklens;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class RiskLensDemoTest {

    private record Captured(int exitCode, String out, String err) {
    }

    private Captured capture(Runnable action) {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBytes, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(errBytes, true, StandardCharsets.UTF_8));
            action.run();
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
        return new Captured(0, outBytes.toString(StandardCharsets.UTF_8),
                errBytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void runsDeterministicDemoAndPrintsEveryStepAndHealth() {
        int[] exitCode = new int[1];
        Captured first = capture(() -> exitCode[0] = RiskLensApplication.runDemo());
        String output = first.out();

        assertThat(exitCode[0]).isZero();
        assertThat(first.err()).isEmpty();
        assertThat(output).startsWith("RISKLENS deterministic demo\n===========================\n");
        assertThat(output).contains("Profile: demo (web server disabled, in-memory H2, "
                + "fixed clock 2026-01-15T10:00:00Z, sequential ids)\n\n");
        assertThat(output).doesNotContain("\r");
        assertThat(output)
                .contains("[01] allow: low-value domestic payment")
                .contains("-> 201 ALLOW   score=0   hits=none id=evl_000000000000000000000001");
        for (int step = 2; step <= 4; step++) {
            assertThat(output).contains("velocity seed " + (step - 1));
            assertThat(output).contains("-> 201 ALLOW   score=0   hits=none id=evl_00000000000000000000000" + step);
        }
        assertThat(output)
                .contains("[05] velocity trigger: 4th payment in 24h window")
                .contains("-> 201 REVIEW  score=50  hits=HIGH_AMOUNT+VELOCITY_24H "
                        + "id=evl_000000000000000000000005");
        assertThat(output)
                .contains("[06] new customer + high amount + cross-border")
                .contains("-> 201 REVIEW  score=45  hits=CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT "
                        + "id=evl_000000000000000000000006");
        assertThat(output)
                .contains("[07] replay: same Idempotency-Key and payload")
                .contains("-> 200 REVIEW  score=45  hits=CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT "
                        + "id=evl_000000000000000000000006 replayed=true");
        assertThat(output).contains("[08] reuse Idempotency-Key with different amount  -> 409 IDEMPOTENCY_KEY_REUSED");
        assertThat(output)
                .contains("[09] decline: new customer + high amount + cross-border")
                .contains("-> 201 DECLINE score=75  "
                        + "hits=HIGH_AMOUNT+CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT "
                        + "id=evl_000000000000000000000007");
        assertThat(output)
                .contains("[10] prior-decline review: cross-border after decline")
                .contains("-> 201 REVIEW  score=35  hits=CROSS_BORDER+PRIOR_DECLINE_24H "
                        + "id=evl_000000000000000000000008");
        assertThat(output).contains("\n[health] status=UP version=1.0.0 rulesVersion=1 "
                + "counts=ALLOW:4 REVIEW:3 DECLINE:1 total:8\n");
        assertThat(output).endsWith("Demo completed successfully.\n");

        int[] secondExitCode = new int[1];
        Captured second = capture(() -> secondExitCode[0] = RiskLensApplication.runDemo());

        assertThat(secondExitCode[0]).isZero();
        assertThat(second.out()).isEqualTo(output);
    }

    @Test
    void reportDemoFailurePrintsRootCauseMessageAndReturnsTwelve() {
        int[] exitCode = new int[1];

        Captured captured = capture(() -> exitCode[0] = RiskLensApplication.reportDemoFailure(
                new IllegalStateException("outer", new IllegalArgumentException("root cause"))));

        assertThat(exitCode[0]).isEqualTo(12);
        assertThat(captured.err()).isEqualTo("error: root cause\n");
        assertThat(captured.out()).isEmpty();
    }

    @Test
    void reportDemoFailureFallsBackToSimpleClassNameWhenMessageIsBlank() {
        int[] exitCode = new int[1];

        Captured captured = capture(() -> exitCode[0] = RiskLensApplication.reportDemoFailure(
                new IllegalStateException("   ")));

        assertThat(exitCode[0]).isEqualTo(12);
        assertThat(captured.err()).isEqualTo("error: IllegalStateException\n");
    }

    @Test
    void reportDemoFailureHandlesNullMessage() {
        int[] exitCode = new int[1];

        Captured captured = capture(() -> exitCode[0] = RiskLensApplication.reportDemoFailure(
                new UnsupportedOperationException()));

        assertThat(exitCode[0]).isEqualTo(12);
        assertThat(captured.err()).isEqualTo("error: UnsupportedOperationException\n");
    }
}
