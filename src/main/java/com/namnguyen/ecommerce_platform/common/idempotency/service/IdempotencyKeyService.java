package com.namnguyen.ecommerce_platform.common.idempotency.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.function.Supplier;

public interface IdempotencyKeyService {

    <T> T executeOnce(IdempotencyRequest request,
                      HttpStatus successStatus,
                      Supplier<T> action);

    Optional<IdempotencyKey> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
}
