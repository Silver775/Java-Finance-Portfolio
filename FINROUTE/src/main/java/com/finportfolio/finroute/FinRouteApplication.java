package com.finportfolio.finroute;

import com.finportfolio.finroute.cli.RouteCommand;
import java.io.PrintWriter;
import java.util.concurrent.ExecutionException;
import picocli.CommandLine;

/** Entry point for the FINROUTE command line application. */
public final class FinRouteApplication {

    public static final int EXIT_OK = 0;
    public static final int EXIT_USAGE = 2;
    public static final int EXIT_REJECTS = 4;
    public static final int EXIT_FATAL = 12;

    private FinRouteApplication() {
    }

    public static void main(String[] args) {
        PrintWriter out = new PrintWriter(System.out, true);
        PrintWriter err = new PrintWriter(System.err, true);
        System.exit(execute(args, out, err));
    }

    public static int execute(String[] args, PrintWriter out, PrintWriter err) {
        CommandLine commandLine = new CommandLine(new RouteCommand(out));
        commandLine.setOut(out);
        commandLine.setErr(err);
        commandLine.setColorScheme(
                CommandLine.Help.defaultColorScheme(CommandLine.Help.Ansi.OFF));
        commandLine.setExecutionExceptionHandler((exception, cmd, parseResult) -> {
            Throwable cause = exception;
            while (cause instanceof ExecutionException && cause.getCause() != null) {
                cause = cause.getCause();
            }
            String message = cause.getMessage();
            if (message == null || message.isBlank()) {
                message = cause.getClass().getSimpleName();
            }
            cmd.getErr().println("error: " + message);
            return EXIT_FATAL;
        });
        return commandLine.execute(args);
    }
}
