package com.namnguyen.ecommerce_platform.common.idempotency.service;

import com.namnguyen.ecommerce_platform.common.idempotency.repository.IdempotencyKeyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

@Slf4j
@Service
public class IdempotencyKeyCleanUpService {

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    private final Clock clock;

    private final Duration ttl;

    public IdempotencyKeyCleanUpService(
            IdempotencyKeyRepository idempotencyKeyRepository,
            Clock clock,
            @Value("${app.idempotency.ttl}") Duration ttl) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.clock = clock;
        this.ttl = ttl;
    }

    @Transactional
    public int deleteExpiredKeys() {
        LocalDateTime cutOff = LocalDateTime.now(clock).minus(ttl);
        int deleted = idempotencyKeyRepository.deleteOlderThan(cutOff);
        log.info("Deleted {} idempotency keys created before {}", deleted, cutOff);
        return deleted;
    }
}
