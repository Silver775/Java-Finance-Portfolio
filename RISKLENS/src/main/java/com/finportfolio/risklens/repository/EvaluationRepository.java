package com.finportfolio.risklens.repository;

import com.finportfolio.risklens.domain.Decision;
import com.finportfolio.risklens.domain.EvaluationRecord;
import com.finportfolio.risklens.domain.RuleHit;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** JDBC persistence for evaluations and their ordered rule hits. */
@Repository
public class EvaluationRepository {

    private static final String EVALUATION_COLUMNS =
            "seq, id, customer_id, merchant_id, amount_minor, currency, card_country, ip_country, "
                    + "idempotency_key, payload_hash, score, decision, rules_version, created_at";

    private final JdbcClient jdbcClient;

    public EvaluationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void insert(EvaluationRecord evaluation) {
        jdbcClient.sql("INSERT INTO evaluations (id, customer_id, merchant_id, amount_minor, currency, "
                        + "card_country, ip_country, idempotency_key, payload_hash, score, decision, "
                        + "rules_version, created_at) VALUES (:id, :customerId, :merchantId, :amountMinor, "
                        + ":currency, :cardCountry, :ipCountry, NULLIF(:idempotencyKey, ''), :payloadHash, "
                        + ":score, :decision, :rulesVersion, :createdAt)")
                .param("id", evaluation.id())
                .param("customerId", evaluation.customerId())
                .param("merchantId", evaluation.merchantId())
                .param("amountMinor", evaluation.amountMinor())
                .param("currency", evaluation.currency())
                .param("cardCountry", evaluation.cardCountry())
                .param("ipCountry", evaluation.ipCountry())
                .param("idempotencyKey", evaluation.idempotencyKey() == null ? "" : evaluation.idempotencyKey())
                .param("payloadHash", evaluation.payloadHash())
                .param("score", evaluation.score())
                .param("decision", evaluation.decision().name())
                .param("rulesVersion", evaluation.rulesVersion())
                .param("createdAt", evaluation.createdAt().toEpochMilli())
                .update();

        List<RuleHit> hits = evaluation.ruleHits();
        for (int index = 0; index < hits.size(); index++) {
            RuleHit hit = hits.get(index);
            jdbcClient.sql("INSERT INTO evaluation_rule_hits (evaluation_id, hit_order, code, points, description) "
                            + "VALUES (:evaluationId, :hitOrder, :code, :points, :description)")
                    .param("evaluationId", evaluation.id())
                    .param("hitOrder", index)
                    .param("code", hit.code())
                    .param("points", hit.points())
                    .param("description", hit.description())
                    .update();
        }
    }

    public Optional<EvaluationRecord> findById(String id) {
        return jdbcClient.sql("SELECT " + EVALUATION_COLUMNS + " FROM evaluations WHERE id = :id")
                .param("id", id)
                .query(this::mapEvaluation)
                .optional()
                .map(this::withRuleHits);
    }

    public Optional<EvaluationRecord> findByIdempotencyKey(String idempotencyKey) {
        return jdbcClient.sql("SELECT " + EVALUATION_COLUMNS
                        + " FROM evaluations WHERE idempotency_key = :idempotencyKey")
                .param("idempotencyKey", idempotencyKey)
                .query(this::mapEvaluation)
                .optional()
                .map(this::withRuleHits);
    }

    public List<EvaluationRecord> findRecent(Decision decision, String customerId, int limit) {
        StringBuilder sql = new StringBuilder("SELECT ").append(EVALUATION_COLUMNS)
                .append(" FROM evaluations WHERE 1 = 1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (decision != null) {
            sql.append(" AND decision = :decision");
            params.put("decision", decision.name());
        }
        if (customerId != null) {
            sql.append(" AND customer_id = :customerId");
            params.put("customerId", customerId);
        }
        sql.append(" ORDER BY created_at DESC, seq DESC LIMIT :limit");
        params.put("limit", limit);
        List<EvaluationRecord> rows = jdbcClient.sql(sql.toString())
                .params(params)
                .query(this::mapEvaluation)
                .list();
        List<EvaluationRecord> result = new ArrayList<>(rows.size());
        for (EvaluationRecord row : rows) {
            result.add(withRuleHits(row));
        }
        return result;
    }

    public long countAllByCustomer(String customerId) {
        return count("SELECT COUNT(*) FROM evaluations WHERE customer_id = :customerId",
                Map.of("customerId", customerId));
    }

    public long countByCustomerSince(String customerId, long sinceEpochMillis) {
        return count("SELECT COUNT(*) FROM evaluations WHERE customer_id = :customerId AND created_at >= :since",
                Map.of("customerId", customerId, "since", sinceEpochMillis));
    }

    public long countDeclinesByCustomerSince(String customerId, long sinceEpochMillis) {
        return count("SELECT COUNT(*) FROM evaluations WHERE customer_id = :customerId "
                        + "AND decision = 'DECLINE' AND created_at >= :since",
                Map.of("customerId", customerId, "since", sinceEpochMillis));
    }

    public Map<Decision, Long> countByDecision() {
        List<Map.Entry<Decision, Long>> rows = jdbcClient.sql(
                        "SELECT decision, COUNT(*) AS total FROM evaluations GROUP BY decision")
                .query((rs, rowNum) -> Map.entry(Decision.valueOf(rs.getString("decision")), rs.getLong("total")))
                .list();
        Map<Decision, Long> counts = new EnumMap<>(Decision.class);
        for (Map.Entry<Decision, Long> row : rows) {
            counts.put(row.getKey(), row.getValue());
        }
        return counts;
    }

    private long count(String sql, Map<String, Object> params) {
        Long value = jdbcClient.sql(sql).params(params).query(Long.class).single();
        return value == null ? 0L : value;
    }

    private EvaluationRecord mapEvaluation(ResultSet rs, int rowNum) throws SQLException {
        long createdAtMillis = rs.getLong("created_at");
        return new EvaluationRecord(
                rs.getLong("seq"),
                rs.getString("id"),
                rs.getString("customer_id"),
                rs.getString("merchant_id"),
                rs.getLong("amount_minor"),
                rs.getString("currency"),
                rs.getString("card_country"),
                rs.getString("ip_country"),
                rs.getString("idempotency_key"),
                rs.getString("payload_hash"),
                rs.getInt("score"),
                Decision.valueOf(rs.getString("decision")),
                rs.getString("rules_version"),
                Instant.ofEpochMilli(createdAtMillis),
                List.of());
    }

    private EvaluationRecord withRuleHits(EvaluationRecord row) {
        List<RuleHit> hits = jdbcClient.sql("SELECT code, points, description FROM evaluation_rule_hits "
                        + "WHERE evaluation_id = :id ORDER BY hit_order")
                .param("id", row.id())
                .query((rs, rowNum) -> new RuleHit(
                        rs.getString("code"), rs.getInt("points"), rs.getString("description")))
                .list();
        return row.withRuleHits(hits);
    }
}
