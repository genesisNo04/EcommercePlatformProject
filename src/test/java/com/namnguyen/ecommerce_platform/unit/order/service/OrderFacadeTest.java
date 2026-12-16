package com.namnguyen.ecommerce_platform.unit.order.service;

import com.namnguyen.ecommerce_platform.common.idempotency.helper.RequestHasher;
import com.namnguyen.ecommerce_platform.common.idempotency.service.IdempotencyExecutor;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderRequest;
import com.namnguyen.ecommerce_platform.order.dto.OrderResponse;
import com.namnguyen.ecommerce_platform.order.enums.OrderStatus;
import com.namnguyen.ecommerce_platform.order.service.OrderFacade;
import com.namnguyen.ecommerce_platform.order.service.OrderService;
import com.namnguyen.ecommerce_platform.product.exception.InsufficientStockException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

import static com.namnguyen.ecommerce_platform.product.error.ProductErrorMessages.insufficientStockForProduct;
import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.VALID_IDEMPOTENCY_KEY;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class OrderFacadeTest {

    private static final String DEAD_LOCK_DETECTED =
            "deadlock detected";

    @Mock
    private OrderService orderService;

    @Mock
    private RequestHasher requestHasher;

    @Mock
    private IdempotencyExecutor idempotencyExecutor;

    private OrderFacade orderFacade;

    @BeforeEach
    void setUp() {
        orderFacade = new OrderFacade(orderService, idempotencyExecutor,requestHasher, 0);
    }

    @Test
    void createOrder_retryToRecover_returnOrderResponse() {
        Long userId = 1L;
        Long orderId = 2L;

        CannotAcquireLockException lockEx = new CannotAcquireLockException(DEAD_LOCK_DETECTED);

        CreateOrderRequest createOrderRequest = new CreateOrderRequest(List.of());

        OrderResponse orderResponse = new OrderResponse(
                orderId,
                userId,
                List.of(),
                BigDecimal.TEN,
                OrderStatus.PENDING_PAYMENT,
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(orderService.createOrder(createOrderRequest, userId)).thenThrow(lockEx).thenThrow(lockEx).thenReturn(orderResponse);

        when(idempotencyExecutor.execute(any(), any(), any(), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        OrderResponse result = orderFacade.createOrder(createOrderRequest, userId, VALID_IDEMPOTENCY_KEY);

        assertThat(result).isSameAs(orderResponse);
        verify(orderService, times(3)).createOrder(createOrderRequest, userId);
    }

    @Test
    void checkoutCart_retryToRecover_returnOrderResponse() {
        Long userId = 1L;
        Long orderId = 2L;

        CannotAcquireLockException lockEx = new CannotAcquireLockException(DEAD_LOCK_DETECTED);

        OrderResponse orderResponse = new OrderResponse(
                orderId,
                userId,
                List.of(),
                BigDecimal.TEN,
                OrderStatus.PENDING_PAYMENT,
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(orderService.checkoutCart(userId)).thenThrow(lockEx).thenThrow(lockEx).thenReturn(orderResponse);

        when(idempotencyExecutor.execute(any(), any(), any(), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        OrderResponse result = orderFacade.checkoutCart(userId, VALID_IDEMPOTENCY_KEY);

        assertThat(result).isSameAs(orderResponse);
        verify(orderService, times(3)).checkoutCart(userId);
    }

    @Test
    void checkoutCart_retryMaxOut_throwsPessimisticLockingFailureException() {
        Long userId = 1L;

        CannotAcquireLockException lockEx = new CannotAcquireLockException(DEAD_LOCK_DETECTED);

        when(orderService.checkoutCart(userId)).thenThrow(lockEx);

        when(idempotencyExecutor.execute(any(), any(), any(), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        PessimisticLockingFailureException ex = assertThrows(
                PessimisticLockingFailureException.class,
                () -> orderFacade.checkoutCart(userId, VALID_IDEMPOTENCY_KEY));

        assertThat(ex).isSameAs(lockEx);
        verify(orderService, times(3)).checkoutCart(userId);
    }

    @Test
    void checkoutCart_noRetryOnBusinessError_throwsStockException() {
        Long userId = 1L;
        String productName = "Test product";

        when(orderService.checkoutCart(userId)).thenThrow(new InsufficientStockException(insufficientStockForProduct(productName)));

        when(idempotencyExecutor.execute(any(), any(), any(), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(3)).get());

        InsufficientStockException ex = assertThrows(
                InsufficientStockException.class,
                () -> orderFacade.checkoutCart(userId, VALID_IDEMPOTENCY_KEY)
        );

        assertThat(ex.getMessage()).isEqualTo(insufficientStockForProduct(productName));
        verify(orderService, times(1)).checkoutCart(userId);
    }
}
