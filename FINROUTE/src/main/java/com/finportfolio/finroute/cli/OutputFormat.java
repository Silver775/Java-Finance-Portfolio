package com.finportfolio.finroute.cli;

import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

/** Supported report formats. */
public enum OutputFormat {
    TEXT,
    JSON;

    /** Picocli converter accepting the lowercase values {@code text} and {@code json}. */
    public static final class Converter implements ITypeConverter<OutputFormat> {

        @Override
        public OutputFormat convert(String value) {
            return switch (value) {
                case "text" -> TEXT;
                case "json" -> JSON;
                default -> throw new TypeConversionException("must be text or json");
            };
        }
    }
}
