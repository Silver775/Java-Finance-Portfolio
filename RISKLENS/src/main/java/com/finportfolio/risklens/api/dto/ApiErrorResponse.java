package com.finportfolio.risklens.api.dto;

/** Error envelope shared by every non-2xx API response. */
public record ApiErrorResponse(ApiError error) {

    /** Error code and human-readable message. */
    public record ApiError(String code, String message) {
    }
}
