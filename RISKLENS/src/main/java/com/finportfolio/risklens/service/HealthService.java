package com.finportfolio.risklens.service;

import com.finportfolio.risklens.api.dto.HealthResponse;
import com.finportfolio.risklens.config.RiskProperties;
import com.finportfolio.risklens.domain.Decision;
import com.finportfolio.risklens.repository.EvaluationRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** Builds the {@code /health} payload from build metadata, rules version and stored rows. */
@Service
public class HealthService {

    private final EvaluationRepository repository;
    private final RiskProperties properties;
    private final BuildProperties buildProperties;

    public HealthService(EvaluationRepository repository, RiskProperties properties,
            ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this.repository = repository;
        this.properties = properties;
        this.buildProperties = buildPropertiesProvider.getIfAvailable();
    }

    public HealthResponse health() {
        Map<Decision, Long> byDecision = repository.countByDecision();
        Map<String, Long> counts = new LinkedHashMap<>();
        long total = 0L;
        for (Decision decision : Decision.values()) {
            long count = byDecision.getOrDefault(decision, 0L);
            counts.put(decision.name(), count);
            total += count;
        }
        counts.put("total", total);
        String version = buildProperties != null && buildProperties.getVersion() != null
                ? buildProperties.getVersion()
                : "unknown";
        return new HealthResponse("UP", version, properties.getRulesVersion(), counts);
    }
}
