package com.finportfolio.risklens;

import com.finportfolio.risklens.demo.DemoRunner;
import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * RISKLENS entry point. With no arguments it starts the REST API on port 8080.
 * With {@code demo} as the first argument it runs the deterministic in-memory walkthrough.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class RiskLensApplication {

    public static final int EXIT_FATAL = 12;

    public static void main(String[] args) {
        if (args.length > 0 && "demo".equals(args[0])) {
            System.exit(runDemo(Arrays.copyOfRange(args, 1, args.length)));
            return;
        }
        SpringApplication.run(RiskLensApplication.class, args);
    }

    /** Runs the demo profile without a web server and returns 0 on success or 12 on failure. */
    public static int runDemo(String... args) {
        try {
            SpringApplication application = new SpringApplication(RiskLensApplication.class);
            application.setWebApplicationType(WebApplicationType.NONE);
            application.setAdditionalProfiles("demo");
            try (ConfigurableApplicationContext context = application.run(args)) {
                return context.getBean(DemoRunner.class).run();
            }
        } catch (RuntimeException ex) {
            return reportDemoFailure(ex);
        }
    }

    static int reportDemoFailure(Throwable failure) {
        System.err.print("error: " + rootMessage(failure) + "\n");
        System.err.flush();
        return EXIT_FATAL;
    }

    static String rootMessage(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        if (message == null || message.isBlank()) {
            return current.getClass().getSimpleName();
        }
        return message;
    }
}
