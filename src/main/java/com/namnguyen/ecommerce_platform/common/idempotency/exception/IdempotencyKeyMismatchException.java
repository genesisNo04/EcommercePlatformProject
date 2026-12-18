package com.namnguyen.ecommerce_platform.common.idempotency.exception;

public class IdempotencyKeyMismatchException extends RuntimeException {
    public IdempotencyKeyMismatchException(String message) {
        super(message);
    }
}
