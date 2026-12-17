package com.finportfolio.risklens.service;

import com.finportfolio.risklens.api.dto.EvaluationListResponse;
import com.finportfolio.risklens.api.dto.EvaluationResponse;
import com.finportfolio.risklens.config.RiskProperties;
import com.finportfolio.risklens.domain.CustomerHistory;
import com.finportfolio.risklens.domain.Decision;
import com.finportfolio.risklens.domain.EvaluationRecord;
import com.finportfolio.risklens.domain.EvaluationRequest;
import com.finportfolio.risklens.domain.RuleEvaluation;
import com.finportfolio.risklens.domain.ValidationPatterns;
import com.finportfolio.risklens.error.ApiException;
import com.finportfolio.risklens.id.IdGenerator;
import com.finportfolio.risklens.repository.EvaluationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates idempotency, rule evaluation, persistence and read queries. */
@Service
public class EvaluationService {

    private static final int MIN_LIST_LIMIT = 1;
    private static final int MAX_LIST_LIMIT = 200;
    private static final Pattern CUSTOMER_ID_PATTERN = Pattern.compile(ValidationPatterns.IDENTIFIER_REGEX);

    private final EvaluationRepository repository;
    private final RiskRuleEngine ruleEngine;
    private final RiskProperties properties;
    private final Clock clock;
    private final IdGenerator idGenerator;

    public EvaluationService(EvaluationRepository repository, RiskRuleEngine ruleEngine,
            RiskProperties properties, Clock clock, IdGenerator idGenerator) {
        this.repository = repository;
        this.ruleEngine = ruleEngine;
        this.properties = properties;
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    /**
     * Evaluates a payment and persists the decision. With an idempotency key, the same
     * key and payload replays the stored evaluation; the same key with a different payload
     * raises a 409 conflict.
     */
    @Transactional
    public EvaluationResponse create(EvaluationRequest request, String rawIdempotencyKey) {
        if (request == null) {
            throw ApiException.invalidRequestBody();
        }
        String idempotencyKey = IdempotencyKeys.validateOrNull(rawIdempotencyKey);
        String payloadHash = PayloadHasher.hash(request);
        if (idempotencyKey != null) {
            Optional<EvaluationRecord> existing = repository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), payloadHash);
            }
        }

        Instant createdAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
        RiskProperties.Rules rules = properties.getRules();
        long nowMillis = createdAt.toEpochMilli();
        CustomerHistory history = new CustomerHistory(
                repository.countAllByCustomer(request.customerId()),
                repository.countByCustomerSince(request.customerId(),
                        nowMillis - rules.getVelocityWindow().toMillis()),
                repository.countDeclinesByCustomerSince(request.customerId(),
                        nowMillis - rules.getPriorDeclineWindow().toMillis()));
        RuleEvaluation evaluation = ruleEngine.evaluate(request, history);
        EvaluationRecord record = new EvaluationRecord(
                0L,
                idGenerator.nextId(),
                request.customerId(),
                request.merchantId(),
                request.amountMinor(),
                request.currency(),
                request.cardCountry(),
                request.ipCountry(),
                idempotencyKey,
                payloadHash,
                evaluation.score(),
                evaluation.decision(),
                properties.getRulesVersion(),
                createdAt,
                evaluation.hits());
        try {
            repository.insert(record);
        } catch (DuplicateKeyException ex) {
            if (idempotencyKey == null) {
                throw ex;
            }
            EvaluationRecord concurrent = repository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> ex);
            return replay(concurrent, payloadHash);
        }
        return EvaluationResponse.from(record, false);
    }

    @Transactional(readOnly = true)
    public EvaluationResponse getById(String id) {
        EvaluationRecord record = repository.findById(id)
                .orElseThrow(() -> ApiException.evaluationNotFound(id));
        return EvaluationResponse.from(record, false);
    }

    @Transactional(readOnly = true)
    public EvaluationListResponse list(String decisionParam, String customerIdParam, int limit) {
        Decision decision = parseDecision(decisionParam);
        String customerId = validateCustomerIdFilter(customerIdParam);
        if (limit < MIN_LIST_LIMIT || limit > MAX_LIST_LIMIT) {
            throw ApiException.invalidQueryParameter(
                    "limit must be between " + MIN_LIST_LIMIT + " and " + MAX_LIST_LIMIT + ".");
        }
        List<EvaluationResponse> items = repository.findRecent(decision, customerId, limit).stream()
                .map(record -> EvaluationResponse.from(record, false))
                .toList();
        return new EvaluationListResponse(items, items.size());
    }

    private static EvaluationResponse replay(EvaluationRecord existing, String payloadHash) {
        if (!existing.payloadHash().equals(payloadHash)) {
            throw ApiException.idempotencyConflict();
        }
        return EvaluationResponse.from(existing, true);
    }

    private static Decision parseDecision(String decisionParam) {
        if (decisionParam == null) {
            return null;
        }
        return switch (decisionParam) {
            case "ALLOW" -> Decision.ALLOW;
            case "REVIEW" -> Decision.REVIEW;
            case "DECLINE" -> Decision.DECLINE;
            default -> throw ApiException.invalidQueryParameter("decision must be one of ALLOW, REVIEW, DECLINE.");
        };
    }

    private static String validateCustomerIdFilter(String customerIdParam) {
        if (customerIdParam == null) {
            return null;
        }
        if (!CUSTOMER_ID_PATTERN.matcher(customerIdParam).matches()) {
            throw ApiException.invalidQueryParameter(
                    "customerId " + ValidationPatterns.IDENTIFIER_MESSAGE + ".");
        }
        return customerIdParam;
    }
}
