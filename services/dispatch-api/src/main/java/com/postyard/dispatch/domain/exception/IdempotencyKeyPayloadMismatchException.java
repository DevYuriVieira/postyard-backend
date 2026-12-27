package com.postyard.dispatch.domain.exception;

public final class IdempotencyKeyPayloadMismatchException extends RuntimeException {

    private final String idempotencyKey;

    public IdempotencyKeyPayloadMismatchException(String idempotencyKey) {
        super("Idempotency-Key '" + idempotencyKey + "' was already used with a different request payload");
        this.idempotencyKey = idempotencyKey;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}
