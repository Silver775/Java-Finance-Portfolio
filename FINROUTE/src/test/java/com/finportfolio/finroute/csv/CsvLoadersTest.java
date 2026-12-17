package com.finportfolio.finroute.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finportfolio.finroute.TestFixtures;
import com.finportfolio.finroute.error.FinRouteException;
import com.finportfolio.finroute.model.Instruction;
import com.finportfolio.finroute.model.InstructionBatch;
import com.finportfolio.finroute.model.Rail;
import com.finportfolio.finroute.model.RailCatalog;
import com.finportfolio.finroute.model.RejectReason;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CsvLoadersTest {

    @TempDir
    private Path tempDir;

    @Test
    void loadsValidRailsAndParsesActiveFlag() {
        String content = TestFixtures.RAIL_HEADER + "\n"
                + "EU-INSTANT,EU Instant,EUR,5,10,5,100,100,200000,5000,1,TRUE\n"
                + "EU-BATCH,EU Batch,EUR,0,2,0,150,5000,3000000,0,1440,false\n";
        Path file = TestFixtures.write(tempDir, "rails.csv", content);

        RailCatalog catalog = RailCsvLoader.load(file);

        assertThat(catalog.rails()).hasSize(2);
        Rail instant = catalog.rails().get(0);
        assertThat(instant.id()).isEqualTo("EU-INSTANT");
        assertThat(instant.name()).isEqualTo("EU Instant");
        assertThat(instant.currency()).isEqualTo("EUR");
        assertThat(instant.fixedFeeMinor()).isEqualTo(5);
        assertThat(instant.variableBps()).isEqualTo(10);
        assertThat(instant.minFeeMinor()).isEqualTo(5);
        assertThat(instant.maxFeeMinor()).isEqualTo(100);
        assertThat(instant.minAmountMinor()).isEqualTo(100);
        assertThat(instant.maxAmountMinor()).isEqualTo(200_000);
        assertThat(instant.dailyCapacityMinor()).isEqualTo(5000);
        assertThat(instant.settlementMinutes()).isEqualTo(1);
        assertThat(instant.active()).isTrue();
        assertThat(catalog.rails().get(1).active()).isFalse();
    }

    @Test
    void acceptsHeaderOnlyRailsFileAndTrimmedFields() {
        String content = TestFixtures.RAIL_HEADER + "\n\n"
                + "  EU-TEST , EU Test , EUR , 5 , 10 , 5 , 100 , 100 , 200000 , 5000 , 1 , true \n";
        Path onlyHeader = TestFixtures.write(tempDir, "empty.csv", TestFixtures.RAIL_HEADER + "\n");
        Path trimmed = TestFixtures.write(tempDir, "trimmed.csv", content);

        assertThat(RailCsvLoader.load(onlyHeader).rails()).isEmpty();
        assertThat(RailCsvLoader.load(trimmed).rails()).hasSize(1);
        assertThat(RailCsvLoader.load(trimmed).rails().get(0).name()).isEqualTo("EU Test");
    }

    @Test
    void rejectsMissingNullAndDirectoryRailsPaths() {
        assertThatThrownBy(() -> RailCsvLoader.load(null))
                .isInstanceOf(FinRouteException.class)
                .hasMessage("rails file path is required");
        assertThatThrownBy(() -> RailCsvLoader.load(tempDir.resolve("missing.csv")))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("rails file not found");
        assertThatThrownBy(() -> RailCsvLoader.load(tempDir))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("rails file not found");
    }

    @Test
    void rejectsInvalidRailsHeader() {
        Path file = TestFixtures.write(tempDir, "rails.csv", "rail_id,name\nEU-TEST,EU Test\n");

        assertThatThrownBy(() -> RailCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("invalid header; expected rail_id,name,currency");
    }

    @Test
    void rejectsRailRowWithWrongColumnCount() {
        Path file = TestFixtures.write(tempDir, "rails.csv",
                TestFixtures.RAIL_HEADER + "\nEU-TEST,EU Test,EUR,5,10,5,100,100,200000,5000,1\n");

        assertThatThrownBy(() -> RailCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("invalid rails file: line 2: expected 12 columns but found 11");
    }

    @Test
    void rejectsDuplicateRailId() {
        Path file = TestFixtures.write(tempDir, "rails.csv",
                TestFixtures.RAIL_HEADER + "\n" + TestFixtures.validRailRow() + "\n"
                        + TestFixtures.validRailRow() + "\n");

        assertThatThrownBy(() -> RailCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("line 3: duplicate rail_id EU-TEST");
    }

    private static Stream<Arguments> invalidRailFields() {
        String tooLongName = "x".repeat(61);
        return Stream.of(
                Arguments.of(0, "eu-bad", "rail_id must match"),
                Arguments.of(0, "E", "rail_id must match"),
                Arguments.of(0, "EUR_1", "rail_id must match"),
                Arguments.of(1, "", "name must be 1-60 characters"),
                Arguments.of(1, tooLongName, "name must be 1-60 characters"),
                Arguments.of(2, "eur", "currency must be 3 uppercase letters"),
                Arguments.of(3, "abc", "fixed_fee_minor must be an integer"),
                Arguments.of(3, "-1", "fixed_fee_minor must be between 0"),
                Arguments.of(3, "1000000000001", "fixed_fee_minor must be between 0"),
                Arguments.of(4, "abc", "variable_fee_bps must be an integer"),
                Arguments.of(4, "-1", "variable_fee_bps must be between 0 and 10000"),
                Arguments.of(4, "10001", "variable_fee_bps must be between 0 and 10000"),
                Arguments.of(5, "-1", "min_fee_minor must be between 0"),
                Arguments.of(5, "1000000000001", "min_fee_minor must be between 0"),
                Arguments.of(6, "4", "max_fee_minor must be >= min_fee_minor"),
                Arguments.of(6, "1000000000001", "max_fee_minor must be >= min_fee_minor"),
                Arguments.of(7, "0", "min_amount_minor must be between 1"),
                Arguments.of(7, "1000000000001", "min_amount_minor must be between 1"),
                Arguments.of(8, "99", "max_amount_minor must be >= min_amount_minor"),
                Arguments.of(8, "1000000000001", "max_amount_minor must be >= min_amount_minor"),
                Arguments.of(9, "-1", "daily_capacity_minor must be between 0"),
                Arguments.of(9, "1000000000000001", "daily_capacity_minor must be between 0"),
                Arguments.of(10, "-1", "settlement_minutes must be between 0 and 10080"),
                Arguments.of(10, "10081", "settlement_minutes must be between 0 and 10080"),
                Arguments.of(11, "yes", "active must be true or false"));
    }

    @ParameterizedTest
    @MethodSource("invalidRailFields")
    void rejectsInvalidRailFieldValues(int index, String value, String expectedFragment) {
        String row = TestFixtures.railRowWithField(index, value);
        Path file = TestFixtures.write(tempDir, "rails.csv", TestFixtures.RAIL_HEADER + "\n" + row + "\n");

        assertThatThrownBy(() -> RailCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("invalid rails file: line 2: " + expectedFragment);
    }

    @Test
    void loadsValidInstructionsWithLineNumbers() {
        String content = TestFixtures.INSTRUCTION_HEADER + "\n"
                + "INS-1001,CLI-001,EUR,2500,1\n"
                + "\n"
                + "INS_1002,CLI_002,GBP,50000,9\n";
        Path file = TestFixtures.write(tempDir, "instructions.csv", content);

        InstructionBatch batch = InstructionCsvLoader.load(file);

        assertThat(batch.rejected()).isEmpty();
        assertThat(batch.valid()).containsExactly(
                new Instruction(2, "INS-1001", "CLI-001", "EUR", 2500, 1),
                new Instruction(3, "INS_1002", "CLI_002", "GBP", 50_000, 9));
    }

    @Test
    void rejectsInvalidInstructionRowsWithStableReasons() {
        String content = TestFixtures.INSTRUCTION_HEADER + "\n"
                + "INS-BAD,CLI-1,EUR,100,2,EXTRA\n"
                + ",CLI-1,EUR,100,2\n"
                + "-INS,CLI-1,EUR,100,2\n"
                + "INS-2,-CLI,EUR,100,2\n"
                + "INS-3,CLI-1,euro,100,2\n"
                + "INS-4,CLI-1,EUR,abc,2\n"
                + "INS-5,CLI-1,EUR,0,2\n"
                + "INS-6,CLI-1,EUR,1000000000001,2\n"
                + "INS-7,CLI-1,EUR,100,x\n"
                + "INS-8,CLI-1,EUR,100,0\n"
                + "INS-9,CLI-1,EUR,100,10\n"
                + "INS-10,CLI-1,EUR,100,2\n"
                + "INS-10,CLI-2,EUR,200,2\n"
                + "INS-11,CLI-3,USD,300,3\n";
        Path file = TestFixtures.write(tempDir, "instructions.csv", content);

        InstructionBatch batch = InstructionCsvLoader.load(file);

        assertThat(batch.valid()).extracting(Instruction::instructionId).containsExactly("INS-10", "INS-11");
        assertThat(batch.rejected()).extracting(r -> r.line() + ":" + r.instructionId() + ":" + r.reason())
                .containsExactly(
                        "2:INS-BAD:INVALID_COLUMNS",
                        "3::INVALID_INSTRUCTION_ID",
                        "4:-INS:INVALID_INSTRUCTION_ID",
                        "5:INS-2:INVALID_CLIENT_ID",
                        "6:INS-3:INVALID_CURRENCY",
                        "7:INS-4:INVALID_AMOUNT",
                        "8:INS-5:INVALID_AMOUNT",
                        "9:INS-6:INVALID_AMOUNT",
                        "10:INS-7:INVALID_PRIORITY",
                        "11:INS-8:INVALID_PRIORITY",
                        "12:INS-9:INVALID_PRIORITY",
                        "14:INS-10:DUPLICATE_INSTRUCTION_ID");
        assertThat(batch.rejected().get(0).reason()).isEqualTo(RejectReason.INVALID_COLUMNS);
    }

    @Test
    void invalidFirstRowDoesNotReserveInstructionIdForDuplicates() {
        String content = TestFixtures.INSTRUCTION_HEADER + "\n"
                + "INS-1,CLI-1,EUR,0,2\n"
                + "INS-1,CLI-2,EUR,100,2\n";
        Path file = TestFixtures.write(tempDir, "instructions.csv", content);

        InstructionBatch batch = InstructionCsvLoader.load(file);

        assertThat(batch.rejected()).extracting(r -> r.reason().name()).containsExactly("INVALID_AMOUNT");
        assertThat(batch.valid()).extracting(Instruction::instructionId).containsExactly("INS-1");
    }

    @Test
    void rejectsMissingInvalidHeaderAndNullInstructionsPath() {
        Path badHeader = TestFixtures.write(tempDir, "bad.csv", "id,client,currency,amount,priority\n");
        Path headerOnly = TestFixtures.write(tempDir, "empty.csv", TestFixtures.INSTRUCTION_HEADER + "\n");

        assertThatThrownBy(() -> InstructionCsvLoader.load(null))
                .isInstanceOf(FinRouteException.class)
                .hasMessage("instructions file path is required");
        assertThatThrownBy(() -> InstructionCsvLoader.load(tempDir.resolve("missing.csv")))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("instructions file not found");
        assertThatThrownBy(() -> InstructionCsvLoader.load(badHeader))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("instructions file: invalid header");
        assertThat(InstructionCsvLoader.load(headerOnly).valid()).isEmpty();
        assertThat(InstructionCsvLoader.load(headerOnly).rejected()).isEmpty();
    }

    @Test
    void rejectsRowsWithDifferentHeaderOrder() {
        String content = "client_id,instruction_id,currency,amount_minor,priority\n"
                + "CLI-1,INS-1,EUR,100,2\n";
        Path file = TestFixtures.write(tempDir, "swapped.csv", content);

        assertThatThrownBy(() -> InstructionCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("invalid header");
    }

    @Test
    void rejectsMalformedCsvQuotes() {
        String content = TestFixtures.INSTRUCTION_HEADER + "\n"
                + "INS-1,\"unterminated,EUR,100,2\n";
        Path file = TestFixtures.write(tempDir, "broken.csv", content);

        assertThatThrownBy(() -> InstructionCsvLoader.load(file))
                .isInstanceOf(FinRouteException.class)
                .hasMessageContaining("instructions file");
        assertThat(List.of(RejectReason.values())).contains(RejectReason.NO_ELIGIBLE_RAIL);
    }
}
