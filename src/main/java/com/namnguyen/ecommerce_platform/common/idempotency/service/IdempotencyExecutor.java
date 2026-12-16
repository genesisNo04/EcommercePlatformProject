package com.namnguyen.ecommerce_platform.common.idempotency.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyKeyMismatchException;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.function.Supplier;

import static com.namnguyen.ecommerce_platform.common.idempotency.error.IdempotencyKeyErrorMessages.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyExecutor {

    private static final String KEY_CONSTRAINT = "uk_idempotency_keys_user_key";
    private final IdempotencyKeyService idempotencyKeyService;
    private final ObjectMapper objectMapper;

    public <T> T execute(IdempotencyRequest request,
                         HttpStatus successStatus,
                         Class<T> responseType,
                         Supplier<T> action) {
        try {
            return idempotencyKeyService.executeOnce(request, successStatus, action);
        } catch (DataIntegrityViolationException e) {
            if (!isKeyConflict(e)) {
                throw e;
            }
            log.info("Idempotency key already used, replaying userId={} key={}",
                    request.userId(), request.idempotencyKey());
            return replay(request, responseType);
        }
    }

    private <T> T replay(IdempotencyRequest request, Class<T> responseType) {
        IdempotencyKey stored = idempotencyKeyService
                .findByUserIdAndIdempotencyKey(request.userId(), request.idempotencyKey())
                .orElseThrow(() -> new IdempotencyConflictException(IDEMPOTENCY_REQUEST_RETRY));

        boolean sameRequest = stored.getEndpoint().equals(request.endpoint())
                && stored.getRequestHash().equals(request.requestHash());

        if (!sameRequest) {
            throw new IdempotencyKeyMismatchException(IDEMPOTENCY_KEY_REUSED);
        }

        return objectMapper.readValue(stored.getResponseBody(), responseType);
    }

    private boolean isKeyConflict(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cve
                && KEY_CONSTRAINT.equalsIgnoreCase(cve.getConstraintName());
    }
}
