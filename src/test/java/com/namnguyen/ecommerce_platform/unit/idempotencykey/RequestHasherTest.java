package com.namnguyen.ecommerce_platform.unit.idempotencykey;

import com.namnguyen.ecommerce_platform.common.idempotency.helper.RequestHasher;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderItemRequest;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderRequest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class RequestHasherTest {

    private final RequestHasher requestHasher = new RequestHasher(JsonMapper.builder().build());

    @Test
    void hashRequest_sameContent_returnsSameHash() {
        CreateOrderRequest firstOrderRequest  = new CreateOrderRequest(
                List.of(new CreateOrderItemRequest(1L, 2),
                        new CreateOrderItemRequest(2L, 3)
                ));
        CreateOrderRequest secondOrderRequest = new CreateOrderRequest(
                List.of(new CreateOrderItemRequest(1L, 2),
                        new CreateOrderItemRequest(2L, 3))
        );

        String firstHash = requestHasher.hashRequest(firstOrderRequest);
        String secondHash = requestHasher.hashRequest(secondOrderRequest);

        assertThat(firstHash).isEqualTo(secondHash);
        assertThat(firstHash).matches("[0-9a-f]{64}");
        assertThat(secondHash).matches("[0-9a-f]{64}");
    }

    @Test
    void hashRequest_differentQuantity_returnsDifferentHash() {
        CreateOrderRequest original = new CreateOrderRequest(List.of(new CreateOrderItemRequest(1L, 3)));
        CreateOrderRequest changed  = new CreateOrderRequest(List.of(new CreateOrderItemRequest(1L, 4)));


        String firstHash = requestHasher.hashRequest(original);
        String secondHash = requestHasher.hashRequest(changed);

        assertThat(firstHash).isNotEqualTo(secondHash);
        assertThat(firstHash).matches("[0-9a-f]{64}");
        assertThat(secondHash).matches("[0-9a-f]{64}");
    }
}
