package com.namnguyen.ecommerce_platform.common.idempotency.error;

public final class IdempotencyKeyErrorMessages {

    public static final String IDEMPOTENCY_REQUEST_IN_PROGRESS =
            "A request with this idempotency key is being processed. Please retry.";

    public static final String IDEMPOTENCY_KEY_REUSED =
            "Idempotency key was already used for a different request.";

    public static final String IDEMPOTENCY_REQUEST_RETRY =
            "The request with this idempotency key could not be completed. Please retry.";

    private IdempotencyKeyErrorMessages() {}
}
