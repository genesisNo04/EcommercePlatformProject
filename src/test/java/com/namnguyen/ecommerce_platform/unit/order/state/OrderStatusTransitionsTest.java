package com.namnguyen.ecommerce_platform.unit.order.state;

import com.namnguyen.ecommerce_platform.order.enums.OrderStatus;
import com.namnguyen.ecommerce_platform.order.exception.InvalidOrderStateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static com.namnguyen.ecommerce_platform.order.state.OrderStatusTransitions.isAllowed;
import static com.namnguyen.ecommerce_platform.order.state.OrderStatusTransitions.validate;
import static com.namnguyen.ecommerce_platform.testutil.messages.OrderTestMessages.*;
import static org.assertj.core.api.Assertions.*;

public class OrderStatusTransitionsTest {

    @ParameterizedTest
    @CsvSource({
            "PENDING_PAYMENT, PAID",
            "PENDING_PAYMENT, CANCELLED",
            "PAID, PROCESSING",
            "PROCESSING, SHIPPED",
            "SHIPPED, DELIVERED"
    })
    void validate_whenTransitionAllowed_doesNotThrow(OrderStatus from, OrderStatus to) {
        assertThat(isAllowed(from, to)).isTrue();
        assertThatCode(() -> validate(from, to)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @MethodSource("rejectedTransitions")
    void validate_whenTransitionRejected_throwsWithMessage(OrderStatus from, OrderStatus to, String expectedMessage) {
        assertThat(isAllowed(from, to)).isFalse();
        assertThatThrownBy(() -> validate(from, to)).isInstanceOf(InvalidOrderStateException.class).hasMessage(expectedMessage);
    }

    static Stream<Arguments> rejectedTransitions() {
        return Stream.of(
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.CANCELLED, ORDER_ALREADY_CANCELLED),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.CANCELLED, DELIVERED_ORDER_CANNOT_BE_CANCELLED),
                Arguments.of(OrderStatus.PAID, OrderStatus.CANCELLED, ORDER_CANNOT_BE_CANCELLED),
                Arguments.of(OrderStatus.PROCESSING, OrderStatus.CANCELLED, ORDER_CANNOT_BE_CANCELLED),
                Arguments.of(OrderStatus.SHIPPED, OrderStatus.CANCELLED, ORDER_CANNOT_BE_CANCELLED),

                Arguments.of(OrderStatus.PAID, OrderStatus.PAID, ORDER_NOT_PENDING_PAYMENT),
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.PAID, ORDER_NOT_PENDING_PAYMENT),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.PAID, ORDER_NOT_PENDING_PAYMENT),
                Arguments.of(OrderStatus.PROCESSING, OrderStatus.PAID, ORDER_NOT_PENDING_PAYMENT),
                Arguments.of(OrderStatus.SHIPPED, OrderStatus.PAID, ORDER_NOT_PENDING_PAYMENT),

                Arguments.of(OrderStatus.CANCELLED, OrderStatus.DELIVERED,
                        invalidOrderStatusTransition(OrderStatus.CANCELLED, OrderStatus.DELIVERED)),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.DELIVERED,
                        invalidOrderStatusTransition(OrderStatus.DELIVERED, OrderStatus.DELIVERED)),
                Arguments.of(OrderStatus.PAID, OrderStatus.DELIVERED,
                        invalidOrderStatusTransition(OrderStatus.PAID, OrderStatus.DELIVERED)),
                Arguments.of(OrderStatus.PROCESSING, OrderStatus.DELIVERED,
                        invalidOrderStatusTransition(OrderStatus.PROCESSING, OrderStatus.DELIVERED)),
                Arguments.of(OrderStatus.PENDING_PAYMENT, OrderStatus.DELIVERED,
                        invalidOrderStatusTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.DELIVERED)),

                Arguments.of(OrderStatus.CANCELLED, OrderStatus.PROCESSING,
                        invalidOrderStatusTransition(OrderStatus.CANCELLED, OrderStatus.PROCESSING)),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.PROCESSING,
                        invalidOrderStatusTransition(OrderStatus.DELIVERED, OrderStatus.PROCESSING)),
                Arguments.of(OrderStatus.SHIPPED, OrderStatus.PROCESSING,
                        invalidOrderStatusTransition(OrderStatus.SHIPPED, OrderStatus.PROCESSING)),
                Arguments.of(OrderStatus.PROCESSING, OrderStatus.PROCESSING,
                        invalidOrderStatusTransition(OrderStatus.PROCESSING, OrderStatus.PROCESSING)),
                Arguments.of(OrderStatus.PENDING_PAYMENT, OrderStatus.PROCESSING,
                        invalidOrderStatusTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.PROCESSING)),

                Arguments.of(OrderStatus.CANCELLED, OrderStatus.SHIPPED,
                        invalidOrderStatusTransition(OrderStatus.CANCELLED, OrderStatus.SHIPPED)),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.SHIPPED,
                        invalidOrderStatusTransition(OrderStatus.DELIVERED, OrderStatus.SHIPPED)),
                Arguments.of(OrderStatus.PAID, OrderStatus.SHIPPED,
                        invalidOrderStatusTransition(OrderStatus.PAID, OrderStatus.SHIPPED)),
                Arguments.of(OrderStatus.SHIPPED, OrderStatus.SHIPPED,
                        invalidOrderStatusTransition(OrderStatus.SHIPPED, OrderStatus.SHIPPED)),
                Arguments.of(OrderStatus.PENDING_PAYMENT, OrderStatus.SHIPPED,
                        invalidOrderStatusTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.SHIPPED)),

                Arguments.of(OrderStatus.PAID, OrderStatus.PENDING_PAYMENT,
                        invalidOrderStatusTransition(OrderStatus.PAID, OrderStatus.PENDING_PAYMENT)),
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.PENDING_PAYMENT,
                        invalidOrderStatusTransition(OrderStatus.CANCELLED, OrderStatus.PENDING_PAYMENT)),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.PENDING_PAYMENT,
                        invalidOrderStatusTransition(OrderStatus.DELIVERED, OrderStatus.PENDING_PAYMENT)),
                Arguments.of(OrderStatus.PENDING_PAYMENT, OrderStatus.PENDING_PAYMENT,
                        invalidOrderStatusTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.PENDING_PAYMENT))
        );
    }

    @Test
    void validate_everyPair_isEitherAllowedOrRejected() {
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                if (isAllowed(from, to)) {
                    assertThatCode(() -> validate(from, to)).doesNotThrowAnyException();
                } else {
                    assertThatThrownBy(() -> validate(from, to))
                            .isInstanceOf(InvalidOrderStateException.class);
                }
            }
        }
    }
}
