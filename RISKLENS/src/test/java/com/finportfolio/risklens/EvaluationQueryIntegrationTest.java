package com.finportfolio.risklens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.finportfolio.risklens.support.ApiIntegrationTestSupport;
import com.finportfolio.risklens.support.TestClockConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class EvaluationQueryIntegrationTest extends ApiIntegrationTestSupport {

    private JsonNode getJson(String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn();
        return json(result);
    }

    private static List<String> ids(JsonNode listResponse) {
        List<String> ids = new ArrayList<>();
        listResponse.get("items").forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    private void expectBadQuery(String name, String value, String expectedMessage) throws Exception {
        mockMvc.perform(get(EVALUATIONS).param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY_PARAMETER"))
                .andExpect(jsonPath("$.error.message").value(expectedMessage));
    }

    @Test
    void listsEvaluationNewestFirstWithDecisionAndCustomerFilters() throws Exception {
        clock.setInstant(BASE);
        String id1 = createId("CUST-A", "MER-1", 1000, "EUR", "DE", "DE");
        clock.advance(Duration.ofMinutes(1));
        String id2 = createId("CUST-B", "MER-2", 60_000, "EUR", "DE", "FR");
        clock.advance(Duration.ofMinutes(1));
        String id3 = createId("CUST-A", "MER-1", 150_000, "EUR", "DE", "FR");
        clock.advance(Duration.ofMinutes(1));
        String id4 = createId("CUST-C", "MER-3", 150_000, "USD", "US", "NG");
        clock.advance(Duration.ofMinutes(1));
        String id5 = createId("CUST-A", "MER-1", 1000, "EUR", "DE", "DE");
        clock.advance(Duration.ofMinutes(1));
        String id6 = createId("CUST-A", "MER-1", 1000, "EUR", "DE", "DE");
        String id7 = createId("CUST-C", "MER-3", 1000, "EUR", "DE", "DE");

        JsonNode all = getJson(EVALUATIONS);

        assertThat(all.get("count").asInt()).isEqualTo(7);
        assertThat(ids(all)).containsExactly(id7, id6, id5, id4, id3, id2, id1);
        assertThat(all.get("items").get(0).get("createdAt").asText()).isEqualTo("2026-01-15T10:05:00Z");
        assertThat(all.get("items").get(1).get("createdAt").asText()).isEqualTo("2026-01-15T10:05:00Z");
        assertThat(all.get("items").get(1).get("score").asInt()).isEqualTo(20);
        assertThat(all.get("items").get(2).get("createdAt").asText()).isEqualTo("2026-01-15T10:04:00Z");
        assertThat(all.get("items").get(6).get("createdAt").asText()).isEqualTo("2026-01-15T10:00:00Z");
        assertThat(all.get("items").get(0).get("replayed").asBoolean()).isFalse();
        assertThat(all.get("items").get(3).get("decision").asText()).isEqualTo("DECLINE");
        assertThat(all.get("items").get(3).get("ruleHits")).hasSize(3);
        assertThat(all.get("items").get(5).get("ruleHits").get(0).get("code").asText())
                .isEqualTo("CROSS_BORDER");

        JsonNode byCustomer = getJson(EVALUATIONS + "?customerId=CUST-A");
        assertThat(byCustomer.get("count").asInt()).isEqualTo(4);
        assertThat(ids(byCustomer)).containsExactly(id6, id5, id3, id1);

        JsonNode byDecision = getJson(EVALUATIONS + "?decision=REVIEW");
        assertThat(byDecision.get("count").asInt()).isEqualTo(2);
        assertThat(ids(byDecision)).containsExactly(id3, id2);

        JsonNode declines = getJson(EVALUATIONS + "?decision=DECLINE");
        assertThat(declines.get("count").asInt()).isEqualTo(1);
        assertThat(ids(declines)).containsExactly(id4);

        JsonNode combined = getJson(EVALUATIONS + "?decision=REVIEW&customerId=CUST-B");
        assertThat(combined.get("count").asInt()).isEqualTo(1);
        assertThat(ids(combined)).containsExactly(id2);

        JsonNode allowedForCustomer = getJson(EVALUATIONS + "?decision=ALLOW&customerId=CUST-C");
        assertThat(allowedForCustomer.get("count").asInt()).isEqualTo(1);
        assertThat(ids(allowedForCustomer)).containsExactly(id7);

        JsonNode limited = getJson(EVALUATIONS + "?limit=2");
        assertThat(limited.get("count").asInt()).isEqualTo(2);
        assertThat(ids(limited)).containsExactly(id7, id6);

        JsonNode limitedForCustomer = getJson(EVALUATIONS + "?customerId=CUST-A&limit=1");
        assertThat(limitedForCustomer.get("count").asInt()).isEqualTo(1);
        assertThat(ids(limitedForCustomer)).containsExactly(id6);

        JsonNode emptyMatch = getJson(EVALUATIONS + "?decision=DECLINE&customerId=CUST-A");
        assertThat(emptyMatch.get("count").asInt()).isZero();
        assertThat(emptyMatch.get("items")).isEmpty();
    }

    @Test
    void returnsEmptyListWhenNoEvaluationsExist() throws Exception {
        JsonNode response = getJson(EVALUATIONS);

        assertThat(response.get("count").asInt()).isZero();
        assertThat(response.get("items")).isEmpty();
    }

    @Test
    void rejectsInvalidListParameters() throws Exception {
        String invalidDecision = "decision must be one of ALLOW, REVIEW, DECLINE.";
        String invalidLimit = "limit must be between 1 and 200.";
        String invalidCustomer = "customerId must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters).";

        expectBadQuery("decision", "MAYBE", invalidDecision);
        expectBadQuery("decision", "allow", invalidDecision);
        expectBadQuery("decision", "", invalidDecision);
        expectBadQuery("limit", "0", invalidLimit);
        expectBadQuery("limit", "201", invalidLimit);
        expectBadQuery("limit", "-1", invalidLimit);
        expectBadQuery("limit", "abc", "Invalid value for query parameter 'limit'.");
        expectBadQuery("customerId", "-bad", invalidCustomer);
        expectBadQuery("customerId", "a".repeat(41), invalidCustomer);
    }

    @Test
    void reportsHealthWithBuildVersionRulesVersionAndDecisionCounts() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.version").value("1.0.0"))
                .andExpect(jsonPath("$.rulesVersion").value("1"))
                .andExpect(jsonPath("$.counts.ALLOW").value(0))
                .andExpect(jsonPath("$.counts.REVIEW").value(0))
                .andExpect(jsonPath("$.counts.DECLINE").value(0))
                .andExpect(jsonPath("$.counts.total").value(0));

        create("CUST-H1", "MER-1", 2500, "EUR", "DE", "DE");
        create("CUST-H2", "MER-1", 60_000, "EUR", "DE", "FR");
        create("CUST-H3", "MER-1", 150_000, "USD", "US", "NG");

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.version").value("1.0.0"))
                .andExpect(jsonPath("$.rulesVersion").value("1"))
                .andExpect(jsonPath("$.counts.ALLOW").value(1))
                .andExpect(jsonPath("$.counts.REVIEW").value(1))
                .andExpect(jsonPath("$.counts.DECLINE").value(1))
                .andExpect(jsonPath("$.counts.total").value(3));
    }

    @Test
    void includesEvaluationsAtExactWindowBoundaryAndExcludesThemOneSecondLater() throws Exception {
        clock.setInstant(BASE);
        for (int index = 0; index < 3; index++) {
            create("CUST-W", "MER-1", 1000, "EUR", "DE", "DE");
        }
        clock.advance(Duration.ofHours(24));

        JsonNode boundaryVelocity = create("CUST-W", "MER-1", 1000, "EUR", "DE", "DE");

        assertThat(boundaryVelocity.get("createdAt").asText()).isEqualTo("2026-01-16T10:00:00Z");
        assertThat(boundaryVelocity.get("score").asInt()).isEqualTo(20);
        assertThat(boundaryVelocity.get("decision").asText()).isEqualTo("ALLOW");
        assertThat(boundaryVelocity.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("VELOCITY_24H");

        clock.advance(Duration.ofSeconds(1));
        JsonNode expiredVelocity = create("CUST-W", "MER-1", 1000, "EUR", "DE", "DE");

        assertThat(expiredVelocity.get("score").asInt()).isZero();
        assertThat(expiredVelocity.get("decision").asText()).isEqualTo("ALLOW");
        assertThat(expiredVelocity.get("ruleHits")).isEmpty();

        JsonNode decline = create("CUST-PD", "MER-2", 150_000, "USD", "US", "NG");
        assertThat(decline.get("decision").asText()).isEqualTo("DECLINE");
        clock.advance(Duration.ofHours(24));
        JsonNode boundaryDecline = create("CUST-PD", "MER-2", 1000, "EUR", "DE", "FR");

        assertThat(boundaryDecline.get("score").asInt()).isEqualTo(35);
        assertThat(boundaryDecline.get("decision").asText()).isEqualTo("REVIEW");
        assertThat(boundaryDecline.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("CROSS_BORDER", "PRIOR_DECLINE_24H");

        clock.advance(Duration.ofSeconds(1));
        JsonNode expiredDecline = create("CUST-PD", "MER-2", 1000, "EUR", "DE", "FR");

        assertThat(expiredDecline.get("score").asInt()).isEqualTo(20);
        assertThat(expiredDecline.get("decision").asText()).isEqualTo("ALLOW");
        assertThat(expiredDecline.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("CROSS_BORDER");
    }

    @Test
    void treatsCustomerAsReturningEvenAfterActivityWindowsExpire() throws Exception {
        create("CUST-OLD", "MER-1", 1000, "EUR", "DE", "DE");
        clock.advance(Duration.ofHours(72));

        JsonNode returning = create("CUST-OLD", "MER-1", 60_000, "EUR", "DE", "FR");

        assertThat(returning.get("score").asInt()).isEqualTo(20);
        assertThat(returning.get("decision").asText()).isEqualTo("ALLOW");
        assertThat(returning.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("CROSS_BORDER");
    }
}
