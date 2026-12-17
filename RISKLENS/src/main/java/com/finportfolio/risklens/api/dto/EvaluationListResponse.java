package com.finportfolio.risklens.api.dto;

import java.util.List;

/** Envelope returned by {@code GET /evaluations}. */
public record EvaluationListResponse(List<EvaluationResponse> items, int count) {

    public EvaluationListResponse {
        items = List.copyOf(items);
    }
}
