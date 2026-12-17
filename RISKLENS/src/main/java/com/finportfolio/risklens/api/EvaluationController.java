package com.finportfolio.risklens.api;

import com.finportfolio.risklens.api.dto.EvaluationListResponse;
import com.finportfolio.risklens.api.dto.EvaluationResponse;
import com.finportfolio.risklens.domain.EvaluationRequest;
import com.finportfolio.risklens.service.EvaluationService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for creating, fetching and listing payment risk evaluations. */
@RestController
@RequestMapping("/evaluations")
public class EvaluationController {

    private final EvaluationService service;

    public EvaluationController(EvaluationService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<EvaluationResponse> create(
            @Valid @RequestBody EvaluationRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        EvaluationResponse response = service.create(request, idempotencyKey);
        if (response.replayed()) {
            return ResponseEntity.ok(response);
        }
        return ResponseEntity.created(URI.create("/evaluations/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public EvaluationResponse getById(@PathVariable String id) {
        return service.getById(id);
    }

    @GetMapping
    public EvaluationListResponse list(
            @RequestParam(required = false) String decision,
            @RequestParam(required = false) String customerId,
            @RequestParam(defaultValue = "50") int limit) {
        return service.list(decision, customerId, limit);
    }
}
