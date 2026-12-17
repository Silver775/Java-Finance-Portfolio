package com.finportfolio.risklens.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Shared setup and helpers for MockMvc-based integration tests. */
public abstract class ApiIntegrationTestSupport {

    protected static final Instant BASE = Instant.parse("2026-01-15T10:00:00Z");
    protected static final String EVALUATIONS = "/evaluations";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcClient jdbcClient;

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    void resetDatabaseAndClock() {
        jdbcClient.sql("DELETE FROM evaluation_rule_hits").update();
        jdbcClient.sql("DELETE FROM evaluations").update();
        clock.setInstant(BASE);
    }

    protected static String body(String customerId, String merchantId, long amountMinor, String currency,
            String cardCountry, String ipCountry) {
        return "{\"customerId\":\"" + customerId + "\",\"merchantId\":\"" + merchantId
                + "\",\"amountMinor\":" + amountMinor + ",\"currency\":\"" + currency
                + "\",\"cardCountry\":\"" + cardCountry + "\",\"ipCountry\":\"" + ipCountry + "\"}";
    }

    protected MvcResult postJson(String json) throws Exception {
        return mockMvc.perform(post(EVALUATIONS).contentType(MediaType.APPLICATION_JSON).content(json))
                .andReturn();
    }

    protected MvcResult postJsonWithKey(String json, String idempotencyKey) throws Exception {
        return mockMvc.perform(post(EVALUATIONS).contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", idempotencyKey).content(json)).andReturn();
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected JsonNode create(String customerId, String merchantId, long amountMinor, String currency,
            String cardCountry, String ipCountry) throws Exception {
        MvcResult result = postJson(body(customerId, merchantId, amountMinor, currency, cardCountry, ipCountry));
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return json(result);
    }

    protected String createId(String customerId, String merchantId, long amountMinor, String currency,
            String cardCountry, String ipCountry) throws Exception {
        return create(customerId, merchantId, amountMinor, currency, cardCountry, ipCountry).get("id").asText();
    }

    protected long evaluationCount() {
        Long count = jdbcClient.sql("SELECT COUNT(*) FROM evaluations").query(Long.class).single();
        return count == null ? 0L : count;
    }
}
