package com.namnguyen.ecommerce_platform.common.idempotency.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
import com.namnguyen.ecommerce_platform.common.idempotency.repository.IdempotencyKeyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class IdempotencyKeyServiceImpl implements IdempotencyKeyService{

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public <T> T executeOnce(IdempotencyRequest idempotencyRequest, HttpStatus successStatus, Supplier<T> action) {
        IdempotencyKey claimedIdempotencyKey = idempotencyKeyRepository
                .saveAndFlush(IdempotencyKey.claim(idempotencyRequest));

        T result = action.get();

        claimedIdempotencyKey.complete(successStatus.value(), objectMapper.writeValueAsString(result));

        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IdempotencyKey> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey) {
        return idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
    }
}
