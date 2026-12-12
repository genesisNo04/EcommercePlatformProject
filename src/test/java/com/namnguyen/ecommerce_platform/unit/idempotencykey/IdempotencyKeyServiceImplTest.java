package com.namnguyen.ecommerce_platform.unit.idempotencykey;

import com.namnguyen.ecommerce_platform.common.exception.NoResourceFoundException;
import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
import com.namnguyen.ecommerce_platform.common.idempotency.repository.IdempotencyKeyRepository;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IdempotencyKeyServiceImplTest {

    record TestResponse(Long id, String name) {}

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    private IdempotencyKeyServiceImpl idempotencyKeyService;

    @Mock
    private Supplier<TestResponse> action;

    @BeforeEach
    void setUp() {
        idempotencyKeyService = new IdempotencyKeyServiceImpl(
                idempotencyKeyRepository,
                JsonMapper.builder().build());
    }

    @Test
    void executeOnce_whenClaimSucceeds_storesResponseAndReturnsResult() {
        Long userId = 1L;
        Long responseId = 2L;
        String idempotencyKey = "26a0d56c-c6aa-4852-8a08-863abdb8c2e3";
        String endpoint = "POST /api/orders";
        String requestHash = "testHash";
        HttpStatus createStatus = HttpStatus.CREATED;
        String name = "Testing";

        TestResponse response = new TestResponse(responseId, name);
        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(userId, idempotencyKey, endpoint, requestHash);

        when(action.get()).thenReturn(response);
        when(idempotencyKeyRepository.saveAndFlush(any(IdempotencyKey.class))).thenAnswer(inv -> inv.getArgument(0));

        TestResponse result = idempotencyKeyService.executeOnce(idempotencyRequest, createStatus, action);

        assertThat(result).isSameAs(response);
        verify(action).get();

        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).saveAndFlush(captor.capture());
        IdempotencyKey saved = captor.getValue();

        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getIdempotencyKey()).isEqualTo(idempotencyKey);
        assertThat(saved.getEndpoint()).isEqualTo(endpoint);
        assertThat(saved.getRequestHash()).isEqualTo(requestHash);

        assertThat(saved.getResponseStatus()).isEqualTo(createStatus.value());
        assertThat(saved.getResponseBody()).isEqualTo(String.format("{\"id\":%s,\"name\":\"%s\"}", responseId, name));
        verifyNoMoreInteractions(idempotencyKeyRepository);
    }

    @Test
    void executeOnce_whenActionFailed_throwsException() {
        Long userId = 1L;
        String idempotencyKey = "26a0d56c-c6aa-4852-8a08-863abdb8c2e3";
        String endpoint = "POST /api/orders";
        String requestHash = "testHash";
        HttpStatus createStatus = HttpStatus.CREATED;

        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(userId, idempotencyKey, endpoint, requestHash);

        when(action.get()).thenThrow(new NoResourceFoundException("Not found"));
        when(idempotencyKeyRepository.saveAndFlush(any(IdempotencyKey.class))).thenAnswer(inv -> inv.getArgument(0));

        NoResourceFoundException ex = assertThrows(
                NoResourceFoundException.class,
                () -> idempotencyKeyService.executeOnce(idempotencyRequest, createStatus, action)
        );

        assertThat(ex.getMessage()).isEqualTo("Not found");
        verify(action).get();

        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).saveAndFlush(captor.capture());
        IdempotencyKey saved = captor.getValue();

        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getIdempotencyKey()).isEqualTo(idempotencyKey);
        assertThat(saved.getEndpoint()).isEqualTo(endpoint);
        assertThat(saved.getRequestHash()).isEqualTo(requestHash);

        assertThat(saved.getResponseStatus()).isNull();
        assertThat(saved.getResponseBody()).isNull();
        verifyNoMoreInteractions(idempotencyKeyRepository);
    }

    @Test
    void executeOnce_whenClaimFails_rethrowsAndDoesNotRunAction() {
        Long userId = 1L;
        String idempotencyKey = "26a0d56c-c6aa-4852-8a08-863abdb8c2e3";
        String endpoint = "POST /api/orders";
        String requestHash = "testHash";
        HttpStatus createStatus = HttpStatus.CREATED;

        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(userId, idempotencyKey, endpoint, requestHash);

        when(idempotencyKeyRepository.saveAndFlush(any(IdempotencyKey.class))).thenThrow(new DataIntegrityViolationException("Duplicate key"));

        DataIntegrityViolationException ex = assertThrows(
                DataIntegrityViolationException.class,
                () -> idempotencyKeyService.executeOnce(idempotencyRequest, createStatus, action)
        );

        assertThat(ex.getMessage()).isEqualTo("Duplicate key");
        verifyNoInteractions(action);
        verify(idempotencyKeyRepository).saveAndFlush(any(IdempotencyKey.class));
        verifyNoMoreInteractions(idempotencyKeyRepository);
    }

    @Test
    void findByUserIdAndIdempotencyKey_whenKeyExist_returnsKey() {
        Long userId = 1L;
        String idempotencyKey = "26a0d56c-c6aa-4852-8a08-863abdb8c2e3";
        String endpoint = "POST /api/orders";
        String requestHash = "testHash";
        String body = "test body";
        HttpStatus createStatus = HttpStatus.CREATED;

        IdempotencyKey testKey =
                IdempotencyKey.builder()
                        .userId(userId)
                        .endpoint(endpoint)
                        .idempotencyKey(idempotencyKey)
                        .requestHash(requestHash)
                        .responseStatus(createStatus.value())
                        .responseBody(body)
                        .build();

        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).thenReturn(Optional.of(testKey));

        assertThat(idempotencyKeyService.findByUserIdAndIdempotencyKey(userId, idempotencyKey))
                .containsSame(testKey);

        verify(idempotencyKeyRepository).findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        verifyNoMoreInteractions(idempotencyKeyRepository);
    }

    @Test
    void findByUserIdAndIdempotencyKey_whenKeyDoesNotExist_returnsEmpty() {
        Long userId = 1L;
        String idempotencyKey = "26a0d56c-c6aa-4852-8a08-863abdb8c2e3";

        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).thenReturn(Optional.empty());

        assertThat(idempotencyKeyService.findByUserIdAndIdempotencyKey(userId, idempotencyKey))
                .isEmpty();

        verify(idempotencyKeyRepository).findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        verifyNoMoreInteractions(idempotencyKeyRepository);
    }

}
