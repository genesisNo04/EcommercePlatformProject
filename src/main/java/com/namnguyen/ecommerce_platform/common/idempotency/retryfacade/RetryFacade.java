package com.namnguyen.ecommerce_platform.common.idempotency.retryfacade;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

@Slf4j
@Component
public class RetryFacade {

    private IdempotencyKeyService idempotencyKeyService;
    private static final int MAX_ATTEMPTS = 3;
    private final long baseDelayMs;

    public RetryFacade(IdempotencyKeyService idempotencyKeyService,
                       @Value("${order.retry.base-delay-ms:50}") long baseDelayMs) {
        this.idempotencyKeyService = idempotencyKeyService;
        this.baseDelayMs = baseDelayMs;
    }


}
