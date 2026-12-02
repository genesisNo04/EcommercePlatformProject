package com.namnguyen.ecommerce_platform.integration.product;

import com.namnguyen.ecommerce_platform.common.caching.CacheNames;
import com.namnguyen.ecommerce_platform.integration.AbstractIntegrationTestSupport;
import com.namnguyen.ecommerce_platform.integration.CacheIntegrationTestConfig;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderItemRequest;
import com.namnguyen.ecommerce_platform.order.dto.CreateOrderRequest;
import com.namnguyen.ecommerce_platform.order.dto.OrderResponse;
import com.namnguyen.ecommerce_platform.order.service.OrderService;
import com.namnguyen.ecommerce_platform.product.dto.ProductResponse;
import com.namnguyen.ecommerce_platform.product.entity.Product;
import com.namnguyen.ecommerce_platform.product.service.ProductService;
import com.namnguyen.ecommerce_platform.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureMockMvc
@TestPropertySource(properties = {"spring.cache.type=redis",})
@Import(CacheIntegrationTestConfig.class)
public class ProductCacheIntegrationTest extends AbstractIntegrationTestSupport {

    @Autowired
    private ProductService productService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @BeforeEach
    void clearCaches() {
        cacheManager.getCache(CacheNames.PRODUCTS).clear();
        cacheManager.getCache(CacheNames.PRODUCT_PAGES).clear();
    }

    @Test
    void getProductById_afterOrderChangesStock_returnsFreshData() {
        Product product = persistDefaultProduct();
        User user = persistDefaultCustomer();
        int quantity = 10;

        ProductResponse productResponse = productService.getProductById(product.getId());

        assertThat(cacheManager.getCache(CacheNames.PRODUCTS).get(product.getId())).isNotNull();
        assertThat(productResponse.quantity()).isEqualTo(product.getQuantity());
        assertThat(productResponse.version()).isEqualTo(0L);

        orderService.createOrder(
                new CreateOrderRequest(List.of(new CreateOrderItemRequest(product.getId(), quantity))),
                user.getId()
        );

        ProductResponse productResponseAfterStockChange = productService.getProductById(product.getId());

        assertThat(productResponseAfterStockChange.quantity()).isEqualTo(product.getQuantity() - quantity);
        assertThat(productResponseAfterStockChange.version()).isEqualTo(1L);
    }

    @Test
    void getProductById_afterOrderCancelled_returnsRestoredStock() {
        Product product = persistDefaultProduct();
        User user = persistDefaultCustomer();
        int quantity = 10;

        ProductResponse productResponse = productService.getProductById(product.getId());

        assertThat(cacheManager.getCache(CacheNames.PRODUCTS).get(product.getId())).isNotNull();
        assertThat(productResponse.quantity()).isEqualTo(product.getQuantity());
        assertThat(productResponse.version()).isEqualTo(0L);

        OrderResponse orderResponse = orderService.createOrder(
                new CreateOrderRequest(List.of(new CreateOrderItemRequest(product.getId(), quantity))),
                user.getId()
        );

        ProductResponse productResponseAfterStockChange = productService.getProductById(product.getId());

        assertThat(cacheManager.getCache(CacheNames.PRODUCTS).get(product.getId())).isNotNull();
        assertThat(productResponseAfterStockChange.quantity()).isEqualTo(product.getQuantity() - quantity);
        assertThat(productResponseAfterStockChange.version()).isEqualTo(1L);

        orderService.cancelOrder(orderResponse.orderId(), user.getId());

        ProductResponse productResponseAfterCancel = productService.getProductById(product.getId());

        assertThat(cacheManager.getCache(CacheNames.PRODUCTS).get(product.getId())).isNotNull();
        assertThat(productResponseAfterCancel.quantity()).isEqualTo(product.getQuantity());
        assertThat(productResponseAfterCancel.version()).isEqualTo(2L);
    }
}
