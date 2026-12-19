package com.namnguyen.ecommerce_platform.payment.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.helper.RequestHasher;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyExecutor;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentFingerprint;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentRequest;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PaymentFacade {

    private static final String SUBMIT_PAYMENT_ENDPOINT = "POST /api/orders/{orderId}/payments";
    private final RequestHasher requestHasher;
    private final IdempotencyExecutor idempotencyExecutor;
    private final PaymentService paymentService;

    // orderId comes from the path, not the body, so it must be part of the fingerprint:
    // otherwise reusing a key for a different order would replay the first order's payment.
    public PaymentResponse submitPayment(Long orderId, Long userId, PaymentRequest paymentRequest, String idempotencyKey) {
        IdempotencyRequest idempotencyRequest = new IdempotencyRequest(
                userId,
                idempotencyKey,
                SUBMIT_PAYMENT_ENDPOINT,
                requestHasher.hashRequest(new PaymentFingerprint(orderId, paymentRequest.paymentMethod()))
        );

        return idempotencyExecutor.execute(
                idempotencyRequest,
                HttpStatus.CREATED,
                PaymentResponse.class,
                () -> paymentService.submitPayment(orderId, userId, paymentRequest)
        );
    }
}
