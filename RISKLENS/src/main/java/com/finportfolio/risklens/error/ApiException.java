package com.finportfolio.risklens.error;

import org.springframework.http.HttpStatus;

/** Expected API failure with a stable error code and HTTP status. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public static ApiException validationFailed(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", message);
    }

    public static ApiException invalidRequestBody() {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_REQUEST_BODY",
                "Request body must be a valid JSON evaluation matching the schema without unknown fields.");
    }

    public static ApiException invalidIdempotencyKey(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_IDEMPOTENCY_KEY", message);
    }

    public static ApiException idempotencyConflict() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                "Idempotency-Key was already used with a different payload.");
    }

    public static ApiException evaluationNotFound(String id) {
        return new ApiException(HttpStatus.NOT_FOUND, "EVALUATION_NOT_FOUND",
                "Evaluation '" + id + "' was not found.");
    }

    public static ApiException invalidQueryParameter(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUERY_PARAMETER", message);
    }
}
