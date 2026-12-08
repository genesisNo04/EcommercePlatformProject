package com.namnguyen.ecommerce_platform.order.state;

import com.namnguyen.ecommerce_platform.order.enums.OrderStatus;
import com.namnguyen.ecommerce_platform.order.exception.InvalidOrderStateException;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

import static com.namnguyen.ecommerce_platform.order.error.OrderErrorMessages.*;

public final class OrderStatusTransitions {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = buildTransitions();

    private OrderStatusTransitions() {}

    private static Map<OrderStatus, Set<OrderStatus>> buildTransitions() {
        Map<OrderStatus, Set<OrderStatus>> map = new EnumMap<>(OrderStatus.class);
        map.put(OrderStatus.PENDING_PAYMENT, EnumSet.of(OrderStatus.PAID, OrderStatus.CANCELLED));
        map.put(OrderStatus.PAID, EnumSet.of(OrderStatus.PROCESSING));
        map.put(OrderStatus.PROCESSING, EnumSet.of(OrderStatus.SHIPPED));
        map.put(OrderStatus.SHIPPED, EnumSet.of(OrderStatus.DELIVERED));
        map.put(OrderStatus.DELIVERED, EnumSet.noneOf(OrderStatus.class));
        map.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
        return Collections.unmodifiableMap(map);
    }

    public static boolean isAllowed(OrderStatus fromStatus, OrderStatus toStatus) {
        return ALLOWED_TRANSITIONS.get(fromStatus).contains(toStatus);
    }

    public static void validate(OrderStatus currentStatus, OrderStatus nextStatus) {
        if (isAllowed(currentStatus, nextStatus)) {
            return;
        }

        if (nextStatus == OrderStatus.CANCELLED) {
            if (currentStatus == OrderStatus.CANCELLED) {
                throw new InvalidOrderStateException(ORDER_ALREADY_CANCELLED);
            }

            if (currentStatus == OrderStatus.DELIVERED) {
                throw new InvalidOrderStateException(DELIVERED_ORDER_CANNOT_BE_CANCELLED);
            }

            throw new InvalidOrderStateException(ORDER_CANNOT_BE_CANCELLED);
        }

        if (nextStatus == OrderStatus.PAID) {
            throw new InvalidOrderStateException(ORDER_NOT_PENDING_PAYMENT);
        }

        throw new InvalidOrderStateException(invalidOrderStatusTransition(currentStatus, nextStatus));
    }
}
