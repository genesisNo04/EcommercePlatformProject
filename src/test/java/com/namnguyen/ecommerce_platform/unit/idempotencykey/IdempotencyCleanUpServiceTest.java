package com.namnguyen.ecommerce_platform.unit.idempotencykey;

import com.namnguyen.ecommerce_platform.common.idempotency.repository.IdempotencyKeyRepository;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyCleanUpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class IdempotencyCleanUpServiceTest {

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC);

    private IdempotencyKeyCleanUpService idempotencyKeyCleanUpService;

    @BeforeEach
    void setUp() {
        idempotencyKeyCleanUpService = new IdempotencyKeyCleanUpService(
                idempotencyKeyRepository, FIXED_CLOCK, Duration.ofHours(24));
    }

    @Test
    void deleteExpiredKeys_returnNumbersOfRecordDeleted() {
        int expectedDelete = 10;
        LocalDateTime expectedCutoff = LocalDateTime.of(2026, 12, 29, 12, 0);

        when(idempotencyKeyRepository.deleteOlderThan(expectedCutoff)).thenReturn(expectedDelete);

        int deletedKeys = idempotencyKeyCleanUpService.deleteExpiredKeys();

        assertThat(deletedKeys).isEqualTo(expectedDelete);
        verify(idempotencyKeyRepository).deleteOlderThan(expectedCutoff);
    }
}
