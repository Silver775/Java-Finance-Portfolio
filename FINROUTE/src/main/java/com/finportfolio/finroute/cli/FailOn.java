package com.finportfolio.finroute.cli;

import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

/** Exit-code policy when the report contains rejected instructions. */
public enum FailOn {
    REJECTS,
    NEVER;

    /** Picocli converter accepting the lowercase values {@code rejects} and {@code never}. */
    public static final class Converter implements ITypeConverter<FailOn> {

        @Override
        public FailOn convert(String value) {
            return switch (value) {
                case "rejects" -> REJECTS;
                case "never" -> NEVER;
                default -> throw new TypeConversionException("must be rejects or never");
            };
        }
    }
}
