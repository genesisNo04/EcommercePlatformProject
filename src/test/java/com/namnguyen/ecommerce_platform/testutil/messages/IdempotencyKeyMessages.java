package com.namnguyen.ecommerce_platform.testutil.messages;

public final class IdempotencyKeyMessages {

    public static final String IDEMPOTENCY_KEY_REUSED =
            "Idempotency key was already used for a different request.";

    private IdempotencyKeyMessages() {}
}
