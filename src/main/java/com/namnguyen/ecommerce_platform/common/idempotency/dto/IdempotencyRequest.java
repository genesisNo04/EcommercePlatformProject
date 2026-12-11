package com.namnguyen.ecommerce_platform.common.idempotency.dto;

public record IdempotencyRequest(Long userId, String idempotencyKey, String endpoint, String requestHash) {
}
