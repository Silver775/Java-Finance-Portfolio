package com.finportfolio.risklens.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Supplies the application {@link Clock}. An optional fixed instant
 * ({@code risklens.fixed-clock}, ISO-8601) makes the demo profile deterministic;
 * otherwise the system UTC clock is used.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${risklens.fixed-clock:}") String fixedClock) {
        if (fixedClock == null || fixedClock.isBlank()) {
            return Clock.systemUTC();
        }
        return Clock.fixed(Instant.parse(fixedClock), ZoneOffset.UTC);
    }
}
