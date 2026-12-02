package com.namnguyen.ecommerce_platform.integration.product;

import com.namnguyen.ecommerce_platform.integration.BaseIntegrationTest;
import com.namnguyen.ecommerce_platform.product.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class ProductSchemaConstraintIntegrationTest extends BaseIntegrationTest {

    private static final String CHECK_VIOLATION_SQL_STATE = "23514";

    @Test
    void updateQuantity_toNegative_isRejectedByCheckConstraint() {

        Product product = persistDefaultProduct();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE products SET quantity = ? WHERE id = ?", -1, product.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> {
                    Throwable root = ((DataIntegrityViolationException) ex).getMostSpecificCause();
                    assertThat(root).isInstanceOf(SQLException.class);
                    assertThat(((SQLException) root).getSQLState()).isEqualTo(CHECK_VIOLATION_SQL_STATE);
                });

        Product savedProduct = productRepository.findById(product.getId()).orElseThrow();
        assertThat(savedProduct.getQuantity()).isEqualTo(product.getQuantity());
    }
}
