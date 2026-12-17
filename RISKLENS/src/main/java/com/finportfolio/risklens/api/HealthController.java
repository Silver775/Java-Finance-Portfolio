package com.finportfolio.risklens.api;

import com.finportfolio.risklens.api.dto.HealthResponse;
import com.finportfolio.risklens.service.HealthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liveness and counters endpoint. */
@RestController
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return healthService.health();
    }
}
