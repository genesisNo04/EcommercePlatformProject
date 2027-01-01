package com.namnguyen.ecommerce_platform.integration.idempotencykey;

import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyCleanUpService;
import com.namnguyen.ecommerce_platform.integration.BaseIntegrationTest;
import com.namnguyen.ecommerce_platform.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.convention.TestBean;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.VALID_IDEMPOTENCY_KEY;
import static org.assertj.core.api.Assertions.assertThat;

public class IdempotencyKeyCleanUpServiceIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private IdempotencyKeyCleanUpService idempotencyKeyCleanUpService;

    @TestBean
    private Clock clock;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    void deleteExpiredKeys_deletesKeyOlderThanTtl() {
        User user = persistDefaultCustomer();

        persistIdempotencyKey(user, VALID_IDEMPOTENCY_KEY, LocalDateTime.now(clock).minusHours(25));

        int deletedCount = idempotencyKeyCleanUpService.deleteExpiredKeys();

        assertThat(deletedCount).isEqualTo(1);
        assertThat(idempotencyKeyRepository.count()).isEqualTo(0);
    }

}
