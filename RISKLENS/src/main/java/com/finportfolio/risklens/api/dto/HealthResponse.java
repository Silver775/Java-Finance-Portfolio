package com.finportfolio.risklens.api.dto;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Service health, rules metadata and persisted counts by decision. */
public record HealthResponse(String status, String version, String rulesVersion, Map<String, Long> counts) {

    public HealthResponse {
        counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }
}
