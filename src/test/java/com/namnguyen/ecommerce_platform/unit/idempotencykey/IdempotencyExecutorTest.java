package com.namnguyen.ecommerce_platform.unit.idempotencykey;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyConflictException;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyKeyMismatchException;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyExecutor;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyKeyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

import java.sql.SQLException;
import java.util.Optional;
import java.util.function.Supplier;

import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.*;
import static com.namnguyen.ecommerce_platform.testutil.messages.IdempotencyKeyMessages.IDEMPOTENCY_KEY_REUSED;
import static com.namnguyen.ecommerce_platform.testutil.messages.IdempotencyKeyMessages.IDEMPOTENCY_REQUEST_RETRY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IdempotencyExecutorTest {

    private static final String KEY_CONSTRAINT = "uk_idempotency_keys_user_key";

    @Mock
    private IdempotencyKeyService idempotencyKeyService;

    private IdempotencyExecutor idempotencyExecutor;

    private record TestResponse(Long id, String name) {}

    @BeforeEach
    void setup() {
        idempotencyExecutor = new IdempotencyExecutor(idempotencyKeyService, JsonMapper.builder().build());
    }

    private DataIntegrityViolationException constraintViolation(String constraintName) {
        var cause = new org.hibernate.exception.ConstraintViolationException(
                "duplicate key", new SQLException("duplicate key", "23505"), constraintName);
        return new DataIntegrityViolationException("could not execute statement", cause);
    }

    @Test
    void execute_whenNoConflict_returnsActionResult() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        TestResponse mockResponse = new TestResponse(1L, "test");
        Supplier<TestResponse> action = () -> mockResponse;

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action)).thenReturn(mockResponse);

        TestResponse testResponse = idempotencyExecutor.execute(idempotencyRequest, createdStatus, TestResponse.class, action);

        assertThat(testResponse).isSameAs(mockResponse);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verify(idempotencyKeyService, never()).findByUserIdAndIdempotencyKey(any(), any());
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenKeyConflict_replaysStoredResponse() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        IdempotencyKey idempotencyKey = IdempotencyKey.claim(idempotencyRequest);
        HttpStatus createdStatus = HttpStatus.CREATED;
        Long id = 1L;
        String name = "test";
        TestResponse freshResponse = new TestResponse(99L, "fresh");
        idempotencyKey.complete(createdStatus.value(), String.format("{\"id\":%s,\"name\":\"%s\"}", id, name));
        Supplier<TestResponse> action = () -> freshResponse;

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action)).thenThrow(constraintViolation(KEY_CONSTRAINT));
        when(idempotencyKeyService.findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey())).thenReturn(Optional.of(idempotencyKey));

        TestResponse testResponse = idempotencyExecutor.execute(idempotencyRequest, createdStatus, TestResponse.class, action);

        assertThat(testResponse).isEqualTo(new TestResponse(id, name));

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verify(idempotencyKeyService).findByUserIdAndIdempotencyKey(
                idempotencyRequest.userId(), idempotencyRequest.idempotencyKey());
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenOtherConstraintIsViolated_rethrowsException() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        Supplier<TestResponse> action = () -> new TestResponse(99L, "fresh");
        DataIntegrityViolationException otherException = constraintViolation("fk_idempotency_keys_user");

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action)).thenThrow(otherException);

        assertThatThrownBy(() -> idempotencyExecutor.execute(idempotencyRequest, createdStatus, TestResponse.class, action))
                .isSameAs(otherException);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenViolationHasNoConstraintCause_rethrowsException() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        Supplier<TestResponse> action = () -> new TestResponse(99L, "fresh");
        DataIntegrityViolationException plainException = new DataIntegrityViolationException("something wrong");

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action)).thenThrow(plainException);

        assertThatThrownBy(() -> idempotencyExecutor.execute(idempotencyRequest, createdStatus, TestResponse.class, action))
                .isSameAs(plainException);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenStoredKeyNotFound_throwsIdempotencyConflictException() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        Supplier<TestResponse> action = () -> new TestResponse(99L, "fresh");

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action)).thenThrow(constraintViolation(KEY_CONSTRAINT));
        when(idempotencyKeyService.findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> idempotencyExecutor.execute(idempotencyRequest, createdStatus, TestResponse.class, action))
                .isInstanceOf(IdempotencyConflictException.class).hasMessage(IDEMPOTENCY_REQUEST_RETRY);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verify(idempotencyKeyService).findByUserIdAndIdempotencyKey(any(), any());
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenRequestHashMismatch_throwsIdempotencyKeyMismatchException() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        Supplier<TestResponse> action = () -> new TestResponse(99L, "fresh");

        IdempotencyRequest anotherIdempotencyRequest = createIdempotencyRequest(
                idempotencyRequest.userId(),
                idempotencyRequest.idempotencyKey(),
                idempotencyRequest.endpoint(),
                "differentHash");

        IdempotencyKey storedKey = IdempotencyKey.claim(anotherIdempotencyRequest);
        storedKey.complete(createdStatus.value(), "{\"id\":1,\"name\":\"test\"}");

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action))
                .thenThrow(constraintViolation(KEY_CONSTRAINT));
        when(idempotencyKeyService.findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey()))
                .thenReturn(Optional.of(storedKey));

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                idempotencyRequest, createdStatus, TestResponse.class, action))
                .isInstanceOf(IdempotencyKeyMismatchException.class).hasMessage(IDEMPOTENCY_KEY_REUSED);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verify(idempotencyKeyService).findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey());
        verifyNoMoreInteractions(idempotencyKeyService);
    }

    @Test
    void execute_whenEndpointMismatch_throwsIdempotencyKeyMismatchException() {
        IdempotencyRequest idempotencyRequest = createDefaultIdempotencyRequest();
        HttpStatus createdStatus = HttpStatus.CREATED;
        Supplier<TestResponse> action = () -> new TestResponse(99L, "fresh");

        IdempotencyRequest anotherIdempotencyRequest = createIdempotencyRequest(
                idempotencyRequest.userId(),
                idempotencyRequest.idempotencyKey(),
                "another-endpoint",
                idempotencyRequest.requestHash());

        IdempotencyKey storedKey = IdempotencyKey.claim(anotherIdempotencyRequest);
        storedKey.complete(createdStatus.value(), "{\"id\":1,\"name\":\"test\"}");

        when(idempotencyKeyService.executeOnce(idempotencyRequest, createdStatus, action))
                .thenThrow(constraintViolation(KEY_CONSTRAINT));
        when(idempotencyKeyService.findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey()))
                .thenReturn(Optional.of(storedKey));

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                idempotencyRequest, createdStatus, TestResponse.class, action))
                .isInstanceOf(IdempotencyKeyMismatchException.class).hasMessage(IDEMPOTENCY_KEY_REUSED);

        verify(idempotencyKeyService).executeOnce(idempotencyRequest, createdStatus, action);
        verify(idempotencyKeyService).findByUserIdAndIdempotencyKey(idempotencyRequest.userId(), idempotencyRequest.idempotencyKey());
        verifyNoMoreInteractions(idempotencyKeyService);
    }
}
