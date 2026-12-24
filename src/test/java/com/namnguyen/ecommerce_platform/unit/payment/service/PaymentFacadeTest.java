package com.namnguyen.ecommerce_platform.unit.payment.service;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import com.namnguyen.ecommerce_platform.common.idempotency.helper.RequestHasher;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyExecutor;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentFingerprint;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentRequest;
import com.namnguyen.ecommerce_platform.payment.dto.PaymentResponse;
import com.namnguyen.ecommerce_platform.payment.enums.PaymentMethod;
import com.namnguyen.ecommerce_platform.payment.service.PaymentFacade;
import com.namnguyen.ecommerce_platform.payment.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.function.Supplier;

import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;


@ExtendWith(MockitoExtension.class)
public class PaymentFacadeTest {

    private static final String SUBMIT_PAYMENT_ENDPOINT = "POST /api/orders/{orderId}/payments";

    @Mock
    private IdempotencyExecutor idempotencyExecutor;

    @Mock
    private PaymentService paymentService;

    private RequestHasher requestHasher;

    private PaymentFacade paymentFacade;

    @BeforeEach
    void setUp() {
        this.requestHasher = new RequestHasher(JsonMapper.builder().build());
        this.paymentFacade = new PaymentFacade(requestHasher, idempotencyExecutor, paymentService);
    }

    @Test
    void submitPayment_whenCalled_sendsFingerprintWithOrderIdToExecutor() {
        Long orderId = 1L;
        Long userId = 2L;

        HttpStatus successStatus = HttpStatus.CREATED;
        PaymentRequest paymentRequest = new PaymentRequest(PaymentMethod.CARD);
        PaymentResponse paymentResponse = createDefaultPaymentResponse(orderId);

        when(paymentService.submitPayment(orderId, userId, paymentRequest)).thenReturn(paymentResponse);
        when(idempotencyExecutor.execute(any(), eq(successStatus), eq(PaymentResponse.class), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        PaymentResponse returnedPaymentResponse = paymentFacade.submitPayment(orderId, userId, paymentRequest, VALID_IDEMPOTENCY_KEY);

        assertThat(returnedPaymentResponse).isSameAs(paymentResponse);

        ArgumentCaptor<IdempotencyRequest> captor = ArgumentCaptor.forClass(IdempotencyRequest.class);
        verify(idempotencyExecutor).execute(captor.capture(), eq(successStatus), eq(PaymentResponse.class), any());

        IdempotencyRequest createdRequest = captor.getValue();

        assertThat(createdRequest.userId()).isEqualTo(userId);
        assertThat(createdRequest.idempotencyKey()).isEqualTo(VALID_IDEMPOTENCY_KEY);
        assertThat(createdRequest.endpoint()).isEqualTo(SUBMIT_PAYMENT_ENDPOINT);
        assertThat(createdRequest.requestHash()).isEqualTo(requestHasher.hashRequest(new PaymentFingerprint(orderId, paymentRequest.paymentMethod())));

        verify(paymentService).submitPayment(orderId, userId, paymentRequest);
        verifyNoMoreInteractions(paymentService, idempotencyExecutor);
    }

    @Test
    void submitPayment_whenOrdersDiffer_sendsDifferentRequestHashes() {
        Long firstOrderId = 1L;
        Long secondOrderId = 3L;
        Long userId = 2L;
        PaymentRequest paymentRequest = new PaymentRequest(PaymentMethod.CARD);

        when(paymentService.submitPayment(firstOrderId, userId, paymentRequest))
                .thenReturn(createDefaultPaymentResponse(firstOrderId));
        when(paymentService.submitPayment(secondOrderId, userId, paymentRequest))
                .thenReturn(createDefaultPaymentResponse(secondOrderId));
        when(idempotencyExecutor.execute(any(), eq(HttpStatus.CREATED), eq(PaymentResponse.class), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        paymentFacade.submitPayment(firstOrderId, userId, paymentRequest, VALID_IDEMPOTENCY_KEY);
        paymentFacade.submitPayment(secondOrderId, userId, paymentRequest, VALID_IDEMPOTENCY_KEY);

        ArgumentCaptor<IdempotencyRequest> captor = ArgumentCaptor.forClass(IdempotencyRequest.class);
        verify(idempotencyExecutor, times(2))
                .execute(captor.capture(), eq(HttpStatus.CREATED), eq(PaymentResponse.class), any());

        List<IdempotencyRequest> sentRequests = captor.getAllValues();
        assertThat(sentRequests).hasSize(2);

        IdempotencyRequest firstRequest = sentRequests.get(0);
        IdempotencyRequest secondRequest = sentRequests.get(1);

        assertThat(firstRequest.requestHash()).isNotEqualTo(secondRequest.requestHash());
        assertThat(firstRequest.userId()).isEqualTo(secondRequest.userId());
        assertThat(firstRequest.idempotencyKey()).isEqualTo(secondRequest.idempotencyKey());
        assertThat(firstRequest.endpoint()).isEqualTo(secondRequest.endpoint());
    }

    @Test
    void submitPayment_whenCalledTwiceWithSameInput_sendsIdenticalRequests() {
        Long orderId = 1L;
        Long userId = 2L;
        PaymentRequest paymentRequest = new PaymentRequest(PaymentMethod.CARD);

        when(paymentService.submitPayment(orderId, userId, paymentRequest))
                .thenReturn(createDefaultPaymentResponse(orderId));
        when(idempotencyExecutor.execute(any(), eq(HttpStatus.CREATED), eq(PaymentResponse.class), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        paymentFacade.submitPayment(orderId, userId, paymentRequest, VALID_IDEMPOTENCY_KEY);
        paymentFacade.submitPayment(orderId, userId, paymentRequest, VALID_IDEMPOTENCY_KEY);

        ArgumentCaptor<IdempotencyRequest> captor = ArgumentCaptor.forClass(IdempotencyRequest.class);
        verify(idempotencyExecutor, times(2))
                .execute(captor.capture(), eq(HttpStatus.CREATED), eq(PaymentResponse.class), any());

        List<IdempotencyRequest> sentRequests = captor.getAllValues();
        assertThat(sentRequests).hasSize(2);
        assertThat(sentRequests.get(0)).isEqualTo(sentRequests.get(1));
    }
}
