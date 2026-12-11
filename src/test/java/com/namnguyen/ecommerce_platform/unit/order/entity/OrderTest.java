package com.namnguyen.ecommerce_platform.unit.order.entity;

import com.namnguyen.ecommerce_platform.order.entity.Order;
import com.namnguyen.ecommerce_platform.order.enums.OrderStatus;
import com.namnguyen.ecommerce_platform.order.exception.InvalidOrderStateException;
import org.junit.jupiter.api.Test;

import static com.namnguyen.ecommerce_platform.testutil.messages.OrderTestMessages.ORDER_NOT_PENDING_PAYMENT;
import static org.assertj.core.api.Assertions.*;

public class OrderTest {

    @Test
    void transitionTo_whenAllowed_changesStatus() {
        OrderStatus statusFrom = OrderStatus.PENDING_PAYMENT;
        OrderStatus statusTo = OrderStatus.PAID;

        Order order = Order.builder().status(statusFrom).build();

        assertThatCode(() -> order.transitionTo(statusTo))
                .doesNotThrowAnyException();

        assertThat(order.getStatus()).isEqualTo(statusTo);
    }

    @Test
    void transitionTo_whenRejected_throwsAndKeepsStatus() {
        OrderStatus statusFrom = OrderStatus.CANCELLED;
        OrderStatus statusTo = OrderStatus.PAID;

        Order order = Order.builder().status(statusFrom).build();

        assertThatThrownBy(() -> order.transitionTo(statusTo))
                .isInstanceOf(InvalidOrderStateException.class).hasMessage(ORDER_NOT_PENDING_PAYMENT);

        assertThat(order.getStatus()).isEqualTo(statusFrom);
    }

    @Test
    void requireStatus_whenStatusMatches_doesNotThrow() {
        OrderStatus status = OrderStatus.PENDING_PAYMENT;

        Order order = Order.builder().status(status).build();

        assertThatCode(() -> order.requireStatus(status, ORDER_NOT_PENDING_PAYMENT))
                .doesNotThrowAnyException();

        assertThat(order.getStatus()).isEqualTo(status);
    }

    @Test
    void requireStatus_whenStatusDiffers_throwsWithGivenMessage() {
        OrderStatus status = OrderStatus.SHIPPED;
        OrderStatus expectedStatus = OrderStatus.PENDING_PAYMENT;

        Order order = Order.builder().status(status).build();

        assertThatThrownBy(() -> order.requireStatus(expectedStatus, ORDER_NOT_PENDING_PAYMENT))
                .isInstanceOf(InvalidOrderStateException.class).hasMessage(ORDER_NOT_PENDING_PAYMENT);

        assertThat(order.getStatus()).isEqualTo(status);
    }
}
