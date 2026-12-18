package com.namnguyen.ecommerce_platform.order.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.helper.RequestHasher;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyExecutor;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderRequest;
import com.namnguyen.ecommerce_platform.order.dto.OrderResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

@Slf4j
@Service
public class OrderFacade {

    private static final String CREATE_ORDER_ENDPOINT = "POST /api/orders";
    private static final String CHECKOUT_ENDPOINT = "POST /api/orders/checkout";
    private static final int MAX_ATTEMPTS = 3;
    private final OrderService orderService;
    private final long baseDelayMs;
    private final RequestHasher requestHasher;
    private final IdempotencyExecutor idempotencyExecutor;

    public OrderFacade(OrderService orderService,
                       IdempotencyExecutor idempotencyExecutor,
                       RequestHasher requestHasher,
                       @Value("${order.retry.base-delay-ms:50}") long baseDelayMs) {
        this.orderService = orderService;
        this.baseDelayMs = baseDelayMs;
        this.requestHasher = requestHasher;
        this.idempotencyExecutor = idempotencyExecutor;
    }

    // Checkout has no request body, so its fingerprint is the hash of an empty request.
    // The cart must not be hashed: a successful checkout empties it, so a genuine retry would be rejected.
    public OrderResponse checkoutCart(Long userId, String idempotencyKey) {
        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(
                userId,
                idempotencyKey,
                CHECKOUT_ENDPOINT,
                requestHasher.hashRequest(Map.of())
        );

        return withRetry(() -> idempotencyExecutor.execute(
                idempotencyRequest,
                HttpStatus.CREATED,
                OrderResponse.class,
                () -> orderService.checkoutCart(userId)
        ), userId);
    }

    public OrderResponse createOrder(CreateOrderRequest request, Long userId, String idempotencyKey) {
        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(
                userId,
                idempotencyKey,
                CREATE_ORDER_ENDPOINT,
                requestHasher.hashRequest(request)
        );

        return withRetry(() -> idempotencyExecutor.execute(
                idempotencyRequest,
                HttpStatus.CREATED,
                OrderResponse.class,
                () -> orderService.createOrder(request, userId)
        ), userId);
    }

    private void sleepWithBackOff(int attempt) {
        long base = baseDelayMs * attempt;
        long jitter = ThreadLocalRandom.current().nextLong(baseDelayMs / 2 + 1);
        try {
            Thread.sleep(base + jitter);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private OrderResponse withRetry(Supplier<OrderResponse> action, Long userId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (PessimisticLockingFailureException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw e;
                }

                log.warn("Lock conflict, retrying attempt={} userId={}", attempt, userId);
                sleepWithBackOff(attempt);
            }
        }
    }
}
