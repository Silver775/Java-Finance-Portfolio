package com.finportfolio.risklens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.finportfolio.risklens.support.ApiIntegrationTestSupport;
import com.finportfolio.risklens.support.TestClockConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class EvaluationApiIntegrationTest extends ApiIntegrationTestSupport {

    private static final String ID_REGEX = "^evl_[0-9a-f]{24}$";
    private static final String IDENTIFIER_MESSAGE =
            "must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters)";

    @Test
    void createsAllowEvaluationAndFetchesItById() throws Exception {
        String request = body("CUST-1", "MER-1", 2500, "EUR", "DE", "DE");

        MvcResult created = mockMvc.perform(post(EVALUATIONS).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Location", matchesPattern("^/evaluations/evl_[0-9a-f]{24}$")))
                .andExpect(jsonPath("$.id", matchesPattern(ID_REGEX)))
                .andExpect(jsonPath("$.customerId").value("CUST-1"))
                .andExpect(jsonPath("$.merchantId").value("MER-1"))
                .andExpect(jsonPath("$.amountMinor").value(2500))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.cardCountry").value("DE"))
                .andExpect(jsonPath("$.ipCountry").value("DE"))
                .andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.decision").value("ALLOW"))
                .andExpect(jsonPath("$.rulesVersion").value("1"))
                .andExpect(jsonPath("$.createdAt").value("2026-01-15T10:00:00Z"))
                .andExpect(jsonPath("$.ruleHits").isEmpty())
                .andExpect(jsonPath("$.replayed").value(false))
                .andReturn();
        String id = json(created).get("id").asText();

        mockMvc.perform(get(EVALUATIONS + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.customerId").value("CUST-1"))
                .andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.decision").value("ALLOW"))
                .andExpect(jsonPath("$.createdAt").value("2026-01-15T10:00:00Z"))
                .andExpect(jsonPath("$.replayed").value(false));
    }

    @Test
    void returnsNotFoundEnvelopeForUnknownEvaluationId() throws Exception {
        mockMvc.perform(get(EVALUATIONS + "/evl_missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("EVALUATION_NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("Evaluation 'evl_missing' was not found."));
    }

    @Test
    void createsReviewWithOrderedHitsAndNewCustomerRuleOnlyAppliesOnce() throws Exception {
        MvcResult created = mockMvc.perform(post(EVALUATIONS).contentType(MediaType.APPLICATION_JSON)
                        .content(body("CUST-CROSS", "MER-2", 60_000, "EUR", "DE", "FR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.score").value(45))
                .andExpect(jsonPath("$.decision").value("REVIEW"))
                .andExpect(jsonPath("$.ruleHits.length()").value(2))
                .andExpect(jsonPath("$.ruleHits[0].code").value("CROSS_BORDER"))
                .andExpect(jsonPath("$.ruleHits[0].points").value(20))
                .andExpect(jsonPath("$.ruleHits[0].description")
                        .value("Card country DE differs from IP country FR."))
                .andExpect(jsonPath("$.ruleHits[1].code").value("NEW_CUSTOMER_HIGH_AMOUNT"))
                .andExpect(jsonPath("$.ruleHits[1].points").value(25))
                .andExpect(jsonPath("$.ruleHits[1].description").value(
                        "No prior evaluations for customer and amount 60000 is at or above 50000."))
                .andReturn();
        String id = json(created).get("id").asText();

        mockMvc.perform(get(EVALUATIONS + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleHits[0].code").value("CROSS_BORDER"))
                .andExpect(jsonPath("$.ruleHits[1].code").value("NEW_CUSTOMER_HIGH_AMOUNT"));

        JsonNode second = create("CUST-CROSS", "MER-2", 60_000, "EUR", "DE", "FR");

        assertThat(second.get("id").asText()).isNotEqualTo(id);
        assertThat(second.get("score").asInt()).isEqualTo(20);
        assertThat(second.get("decision").asText()).isEqualTo("ALLOW");
        assertThat(second.get("ruleHits")).hasSize(1);
        assertThat(second.get("ruleHits").get(0).get("code").asText()).isEqualTo("CROSS_BORDER");
    }

    @Test
    void createsDeclineAndPriorDeclineReviewForSameCustomer() throws Exception {
        JsonNode decline = create("CUST-D", "MER-4", 150_000, "USD", "US", "NG");

        assertThat(decline.get("score").asInt()).isEqualTo(75);
        assertThat(decline.get("decision").asText()).isEqualTo("DECLINE");
        assertThat(decline.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("HIGH_AMOUNT", "CROSS_BORDER", "NEW_CUSTOMER_HIGH_AMOUNT");

        JsonNode priorDecline = create("CUST-D", "MER-4", 1000, "EUR", "DE", "FR");

        assertThat(priorDecline.get("score").asInt()).isEqualTo(35);
        assertThat(priorDecline.get("decision").asText()).isEqualTo("REVIEW");
        assertThat(priorDecline.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("CROSS_BORDER", "PRIOR_DECLINE_24H");
        assertThat(priorDecline.get("ruleHits").get(1).get("description").asText())
                .isEqualTo("Customer has 1 prior DECLINE evaluations within PT24H (threshold 1).");
    }

    @Test
    void triggersVelocityOnFourthEvaluationForSameCustomer() throws Exception {
        for (int index = 1; index <= 3; index++) {
            JsonNode seed = create("CUST-V", "MER-5", 1000, "EUR", "DE", "DE");
            assertThat(seed.get("decision").asText()).isEqualTo("ALLOW");
            assertThat(seed.get("ruleHits")).isEmpty();
        }

        JsonNode fourth = create("CUST-V", "MER-5", 100_000, "EUR", "DE", "DE");

        assertThat(fourth.get("score").asInt()).isEqualTo(50);
        assertThat(fourth.get("decision").asText()).isEqualTo("REVIEW");
        assertThat(fourth.get("ruleHits")).extracting(node -> node.get("code").asText())
                .containsExactly("HIGH_AMOUNT", "VELOCITY_24H");
        assertThat(fourth.get("ruleHits").get(1).get("description").asText())
                .isEqualTo("Customer has 3 prior evaluations within PT24H (threshold 3).");
    }

    @Test
    void replaysSameIdempotencyKeyAndPayloadWithoutCreatingANewRow() throws Exception {
        String request = body("CUST-I1", "MER-1", 60_000, "EUR", "DE", "FR");
        MvcResult first = postJsonWithKey(request, "idem-key-1");
        assertThat(first.getResponse().getStatus()).isEqualTo(201);
        String id = json(first).get("id").asText();
        assertThat(json(first).get("replayed").asBoolean()).isFalse();
        assertThat(first.getResponse().getHeader("Location")).isEqualTo(EVALUATIONS + "/" + id);

        MvcResult replay = postJsonWithKey(request, "idem-key-1");

        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        JsonNode replayed = json(replay);
        assertThat(replayed.get("id").asText()).isEqualTo(id);
        assertThat(replayed.get("replayed").asBoolean()).isTrue();
        assertThat(replayed.get("decision").asText()).isEqualTo("REVIEW");
        assertThat(replayed.get("score").asInt()).isEqualTo(45);
        assertThat(replayed.get("ruleHits")).hasSize(2);
        assertThat(replay.getResponse().getHeader("Location")).isNull();
        assertThat(evaluationCount()).isEqualTo(1L);
        assertThat(jdbcClient.sql("SELECT COUNT(*) FROM evaluation_rule_hits").query(Long.class).single())
                .isEqualTo(2L);
    }

    @Test
    void rejectsReusedIdempotencyKeyWithDifferentPayload() throws Exception {
        String firstRequest = body("CUST-I2", "MER-1", 60_000, "EUR", "DE", "FR");
        MvcResult first = postJsonWithKey(firstRequest, "idem-key-2");
        assertThat(first.getResponse().getStatus()).isEqualTo(201);
        String id = json(first).get("id").asText();

        MvcResult conflict = postJsonWithKey(body("CUST-I2", "MER-1", 65_000, "EUR", "DE", "FR"), "idem-key-2");

        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        JsonNode error = json(conflict).get("error");
        assertThat(error.get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(error.get("message").asText())
                .isEqualTo("Idempotency-Key was already used with a different payload.");
        assertThat(evaluationCount()).isEqualTo(1L);

        MvcResult replay = postJsonWithKey(firstRequest, "idem-key-2");
        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(replay).get("id").asText()).isEqualTo(id);
        assertThat(json(replay).get("replayed").asBoolean()).isTrue();
    }

    @Test
    void createsDistinctEvaluationsForDifferentKeysOrNoKey() throws Exception {
        String request = body("CUST-I3", "MER-1", 2500, "EUR", "DE", "DE");
        MvcResult first = postJsonWithKey(request, "idem-key-3");
        MvcResult second = postJsonWithKey(request, "idem-key-4");
        MvcResult third = postJson(request);

        assertThat(first.getResponse().getStatus()).isEqualTo(201);
        assertThat(second.getResponse().getStatus()).isEqualTo(201);
        assertThat(third.getResponse().getStatus()).isEqualTo(201);
        assertThat(List.of(json(first).get("id").asText(), json(second).get("id").asText(),
                json(third).get("id").asText())).doesNotHaveDuplicates();
        assertThat(evaluationCount()).isEqualTo(3L);
        assertThat(json(second).get("replayed").asBoolean()).isFalse();
        assertThat(json(third).get("replayed").asBoolean()).isFalse();
    }

    @Test
    void rejectsInvalidIdempotencyKeys() throws Exception {
        String request = body("CUST-I4", "MER-1", 2500, "EUR", "DE", "DE");
        List<String> invalidKeys = List.of("k".repeat(81), "-starts-with-dash", "has space", "", "ñandú");

        for (String key : invalidKeys) {
            MvcResult result = postJsonWithKey(request, key);
            assertThat(result.getResponse().getStatus()).as("key=[%s]", key).isEqualTo(422);
            JsonNode error = json(result).get("error");
            assertThat(error.get("code").asText()).as("key=[%s]", key).isEqualTo("INVALID_IDEMPOTENCY_KEY");
            assertThat(error.get("message").asText()).startsWith("Idempotency-Key must match ");
        }
        assertThat(evaluationCount()).isZero();
    }

    @Test
    void rejectsInvalidRequestFieldsWithSortedValidationMessages() throws Exception {
        String request = body("-bad", "bad id", 0, "eur", "DEU", "f1");

        MvcResult result = postJson(request);

        assertThat(result.getResponse().getStatus()).isEqualTo(422);
        JsonNode error = json(result).get("error");
        assertThat(error.get("code").asText()).isEqualTo("VALIDATION_FAILED");
        String expected = String.join("; ",
                "amountMinor: must be greater than or equal to 1",
                "cardCountry: must match ^[A-Z]{2}$ (two uppercase letters)",
                "currency: must match ^[A-Z]{3}$ (three uppercase letters)",
                "customerId: " + IDENTIFIER_MESSAGE,
                "ipCountry: must match ^[A-Z]{2}$ (two uppercase letters)",
                "merchantId: " + IDENTIFIER_MESSAGE);
        assertThat(error.get("message").asText()).isEqualTo(expected);
        assertThat(evaluationCount()).isZero();
    }

    @Test
    void rejectsMissingFieldsWithNotNullMessages() throws Exception {
        MvcResult result = postJson("{}");

        assertThat(result.getResponse().getStatus()).isEqualTo(422);
        JsonNode error = json(result).get("error");
        assertThat(error.get("code").asText()).isEqualTo("VALIDATION_FAILED");
        assertThat(error.get("message").asText()).isEqualTo(String.join("; ",
                "amountMinor: must not be null",
                "cardCountry: must not be null",
                "currency: must not be null",
                "customerId: must not be null",
                "ipCountry: must not be null",
                "merchantId: must not be null"));
    }

    @Test
    void rejectsUnknownMalformedAndWrongTypeBodies() throws Exception {
        String unknownField = "{\"customerId\":\"C1\",\"merchantId\":\"M1\",\"amountMinor\":100,"
                + "\"currency\":\"EUR\",\"cardCountry\":\"DE\",\"ipCountry\":\"DE\",\"extra\":true}";
        String wrongType = "{\"customerId\":\"C1\",\"merchantId\":\"M1\",\"amountMinor\":\"abc\","
                + "\"currency\":\"EUR\",\"cardCountry\":\"DE\",\"ipCountry\":\"DE\"}";

        for (String payload : List.of(unknownField, "{\"customerId\":", wrongType, "", "null", "[1,2]")) {
            MvcResult result = postJson(payload);
            assertThat(result.getResponse().getStatus()).as("payload=[%s]", payload).isEqualTo(422);
            JsonNode error = json(result).get("error");
            assertThat(error.get("code").asText()).as("payload=[%s]", payload).isEqualTo("INVALID_REQUEST_BODY");
            assertThat(error.get("message").asText()).isEqualTo(
                    "Request body must be a valid JSON evaluation matching the schema without unknown fields.");
        }
        assertThat(evaluationCount()).isZero();
    }

    @Test
    void returns415ForNonJsonContentType() throws Exception {
        mockMvc.perform(post(EVALUATIONS).contentType(MediaType.TEXT_PLAIN).content("not json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.error.message").value("Content-Type must be application/json."));
    }

    @Test
    void returns405ForUnsupportedHttpMethod() throws Exception {
        mockMvc.perform(delete(EVALUATIONS + "/evl_000000000000000000000001"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));

        mockMvc.perform(put(EVALUATIONS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void returns404EnvelopeForUnknownRoute() throws Exception {
        mockMvc.perform(get("/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message", containsString("Resource not found")));
    }

    @Test
    void returnsJsonEnvelopeShapeWithOnlyCodeAndMessage() throws Exception {
        MvcResult result = postJson(body("-bad", "MER-1", 100, "EUR", "DE", "DE"));

        JsonNode error = json(result).get("error");
        assertThat(error.size()).isEqualTo(2);
        assertThat(error.has("code")).isTrue();
        assertThat(error.has("message")).isTrue();
    }
}
