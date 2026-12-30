package com.namnguyen.ecommerce_platform.common.idempotency.job;

import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyCleanUpService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IdempotencyKeyCleanUpJob {

    private final IdempotencyKeyCleanUpService idempotencyKeyCleanUpService;

    @Scheduled(cron = "${app.idempotency.cleanup-cron}")
    public void run() {
        idempotencyKeyCleanUpService.deleteExpiredKeys();
    }
}
