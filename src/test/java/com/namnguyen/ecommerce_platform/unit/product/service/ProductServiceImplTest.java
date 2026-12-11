package com.namnguyen.ecommerce_platform.unit.product.service;

import com.namnguyen.ecommerce_platform.common.exception.NoResourceFoundException;
import com.namnguyen.ecommerce_platform.common.response.PageResponse;
import com.namnguyen.ecommerce_platform.product.dto.*;
import com.namnguyen.ecommerce_platform.product.entity.Product;
import com.namnguyen.ecommerce_platform.product.enums.ProductStatus;
import com.namnguyen.ecommerce_platform.product.exception.ProductVersionConflictException;
import com.namnguyen.ecommerce_platform.product.repository.ProductRepository;
import com.namnguyen.ecommerce_platform.product.service.ProductLookupService;
import com.namnguyen.ecommerce_platform.product.service.ProductServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.namnguyen.ecommerce_platform.product.error.ProductErrorMessages.PRODUCT_HAS_BEEN_MODIFIED;
import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.*;
import static com.namnguyen.ecommerce_platform.testutil.messages.ProductTestMessages.*;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductLookupService productLookupService;

    @InjectMocks
    private ProductServiceImpl productService;

    @Test
    void createProduct_returnsProductResponse() {
        Long productId = 1L;

        ProductCreateRequest productCreateRequest = createDefaultProductCreateRequest();

        when(productRepository.save(any(Product.class)))
                .thenAnswer(inv -> {
                    Product productToSave = inv.getArgument(0);
                    productToSave.setId(productId);
                    return productToSave;
                });

        ProductResponse productResponse = productService.createProduct(productCreateRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(productCreateRequest.name());
        assertThat(productResponse.description()).isEqualTo(productCreateRequest.description());
        assertThat(productResponse.price()).isEqualByComparingTo(productCreateRequest.price());
        assertThat(productResponse.quantity()).isEqualTo(productCreateRequest.quantity());
        assertThat(productResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        ArgumentCaptor<Product> productCaptor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(productCaptor.capture());

        Product savedProduct = productCaptor.getValue();

        assertThat(savedProduct.getName()).isEqualTo(productCreateRequest.name());
        assertThat(savedProduct.getDescription()).isEqualTo(productCreateRequest.description());
        assertThat(savedProduct.getPrice()).isEqualByComparingTo(productCreateRequest.price());
        assertThat(savedProduct.getQuantity()).isEqualTo(productCreateRequest.quantity());
        assertThat(savedProduct.getStatus()).isEqualTo(ProductStatus.ACTIVE);

        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void createProduct_whenQuantityIsZero_returnsOutOfStockProductResponse() {
        Long productId = 1L;

        ProductCreateRequest productCreateRequest = createProductCreateRequest(
                VALID_PRODUCT_NAME,
                VALID_PRODUCT_DESCRIPTION,
                VALID_PRODUCT_PRICE,
                0
        );

        when(productRepository.save(any(Product.class)))
                .thenAnswer(inv -> {
                    Product productToSave = inv.getArgument(0);
                    productToSave.setId(productId);
                    return productToSave;
                });

        ProductResponse productResponse = productService.createProduct(productCreateRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(productCreateRequest.name());
        assertThat(productResponse.quantity()).isEqualTo(0);
        assertThat(productResponse.status()).isEqualTo(ProductStatus.OUT_OF_STOCK);

        ArgumentCaptor<Product> productCaptor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(productCaptor.capture());

        Product capturedProduct = productCaptor.getValue();

        assertThat(capturedProduct.getQuantity()).isEqualTo(0);
        assertThat(capturedProduct.getStatus()).isEqualTo(ProductStatus.OUT_OF_STOCK);

        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void getProductById_whenProductExists_returnsProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        when(productLookupService.getProductById(productId))
                .thenReturn(product);

        ProductResponse productResponse = productService.getProductById(productId);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(product.getName());
        assertThat(productResponse.description()).isEqualTo(product.getDescription());
        assertThat(productResponse.price()).isEqualByComparingTo(product.getPrice());
        assertThat(productResponse.quantity()).isEqualTo(product.getQuantity());
        assertThat(productResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        verify(productLookupService).getProductById(productId);
        verifyNoMoreInteractions(productLookupService);
    }

    @Test
    void getProductById_whenProductDoesNotExist_throwsNoResourceFoundException() {
        Long productId = 999L;
        when(productLookupService.getProductById(productId))
                .thenThrow(new NoResourceFoundException(productNotFoundWithId(productId)));

        NoResourceFoundException ex = assertThrows(
                NoResourceFoundException.class,
                () -> productService.getProductById(productId)
        );

        assertThat(ex).isNotNull();
        assertThat(ex.getMessage()).isEqualTo(productNotFoundWithId(productId));

        verifyNoMoreInteractions(productLookupService);
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void getAllProducts_whenProductsExist_returnsPagedProductResponses() {
        Long firstProductId = 1L;
        Long secondProductId = 2L;
        Product firstProduct = createDefaultProduct(firstProductId);
        Product secondProduct = createDefaultProduct(secondProductId);

        List<Product> products = List.of(
                firstProduct, secondProduct
        );
        Pageable pageable = PageRequest.of(0, 10);
        Page<Product> productPage = new PageImpl<>(products, pageable, products.size());

        when(productRepository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(productPage);

        ProductFilterRequest productFilterRequest = new ProductFilterRequest(null, null, null, null);

        PageResponse<ProductResponse> productResponses = productService.getAllProducts(productFilterRequest, pageable);

        assertThat(productResponses).isNotNull();
        assertThat(productResponses.content()).hasSize(2);
        assertThat(productResponses.page()).isEqualTo(0);
        assertThat(productResponses.size()).isEqualTo(10);
        assertThat(productResponses.totalElements()).isEqualTo(2);
        assertThat(productResponses.totalPages()).isEqualTo(1);
        assertThat(productResponses.first()).isTrue();
        assertThat(productResponses.last()).isTrue();

        ProductResponse firstProductResponse = productResponses.content().getFirst();

        assertThat(firstProductResponse.id()).isEqualTo(firstProductId);
        assertThat(firstProductResponse.name()).isEqualTo(firstProduct.getName());
        assertThat(firstProductResponse.description()).isEqualTo(firstProduct.getDescription());
        assertThat(firstProductResponse.price()).isEqualByComparingTo(firstProduct.getPrice());
        assertThat(firstProductResponse.quantity()).isEqualTo(firstProduct.getQuantity());
        assertThat(firstProductResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        ProductResponse secondProductResponse = productResponses.content().get(1);

        assertThat(secondProductResponse.id()).isEqualTo(secondProductId);
        assertThat(secondProductResponse.name()).isEqualTo(secondProduct.getName());
        assertThat(secondProductResponse.description()).isEqualTo(secondProduct.getDescription());
        assertThat(secondProductResponse.price()).isEqualByComparingTo(secondProduct.getPrice());
        assertThat(secondProductResponse.quantity()).isEqualTo(secondProduct.getQuantity());
        assertThat(secondProductResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        verify(productRepository).findAll(any(Specification.class), eq(pageable));
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void getAllProducts_whenNoProductsExist_returnsEmptyPage() {
        List<Product> products = List.of();
        Pageable pageable = PageRequest.of(1, 2);
        Page<Product> productPage = new PageImpl<>(products, pageable, 6);

        when(productRepository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(productPage);

        ProductFilterRequest productFilterRequest = new ProductFilterRequest(null, null, null, null);

        PageResponse<ProductResponse> productResponses = productService.getAllProducts(productFilterRequest, pageable);

        assertThat(productResponses).isNotNull();
        assertThat(productResponses.content()).isEmpty();
        assertThat(productResponses.page()).isEqualTo(1);
        assertThat(productResponses.size()).isEqualTo(2);
        assertThat(productResponses.totalElements()).isEqualTo(6);
        assertThat(productResponses.totalPages()).isEqualTo(3);
        assertThat(productResponses.first()).isFalse();
        assertThat(productResponses.last()).isFalse();

        verify(productRepository).findAll(any(Specification.class), eq(pageable));
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void putProduct_whenProductExists_returnsProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        ProductPutRequest productPutRequest = createDefaultProductPutRequest();

        when(productLookupService.getProductById(productId)).thenReturn(product);

        ProductResponse productResponse = productService.putProduct(productId, productPutRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(productPutRequest.name());
        assertThat(productResponse.description()).isEqualTo(productPutRequest.description());
        assertThat(productResponse.price()).isEqualByComparingTo(productPutRequest.price());
        assertThat(productResponse.quantity()).isEqualTo(productPutRequest.quantity());
        assertThat(productResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).flush();
        verifyNoMoreInteractions(productRepository);
        verifyNoMoreInteractions(productLookupService);

        assertThat(product.getName())
                .isEqualTo(productPutRequest.name());
        assertThat(product.getDescription())
                .isEqualTo(productPutRequest.description());
        assertThat(product.getPrice())
                .isEqualByComparingTo(productPutRequest.price());
        assertThat(product.getQuantity())
                .isEqualTo(productPutRequest.quantity());
        assertThat(product.getStatus())
                .isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    void putProduct_whenVersionMismatch_throwsProductVersionConflictException() {
        Long productId = 1L;
        Product product = createDefaultProduct(productId);
        ProductPutRequest request = createProductPutRequest(
                VALID_UPDATE_PRODUCT_NAME, VALID_UPDATE_PRODUCT_DESCRIPTION,
                VALID_UPDATE_PRODUCT_PRICE, VALID_UPDATE_PRODUCT_QUANTITY, 1L);

        when(productLookupService.getProductById(productId)).thenReturn(product);

        ProductVersionConflictException ex = assertThrows(
                ProductVersionConflictException.class,
                () -> productService.putProduct(productId, request));

        assertThat(ex.getMessage()).isEqualTo(PRODUCT_HAS_BEEN_MODIFIED);
        assertThat(product.getName()).isEqualTo(VALID_PRODUCT_NAME);
        verifyNoInteractions(productRepository);
    }

    @Test
    void putProduct_whenQuantityIsZero_returnsOutOfStockProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        ProductPutRequest productPutRequest = createProductPutRequest(
                VALID_UPDATE_PRODUCT_NAME,
                VALID_UPDATE_PRODUCT_DESCRIPTION,
                VALID_UPDATE_PRODUCT_PRICE,
                0,
                0L
        );

        when(productLookupService.getProductById(productId)).thenReturn(product);

        ProductResponse productResponse = productService.putProduct(productId, productPutRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(productPutRequest.name());
        assertThat(productResponse.description()).isEqualTo(productPutRequest.description());
        assertThat(productResponse.price()).isEqualByComparingTo(productPutRequest.price());
        assertThat(productResponse.quantity()).isEqualTo(productPutRequest.quantity());
        assertThat(productResponse.status()).isEqualTo(ProductStatus.OUT_OF_STOCK);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).flush();
        verifyNoMoreInteractions(productRepository);
        verifyNoMoreInteractions(productLookupService);

        assertThat(product.getName())
                .isEqualTo(productPutRequest.name());
        assertThat(product.getDescription())
                .isEqualTo(productPutRequest.description());
        assertThat(product.getPrice())
                .isEqualByComparingTo(productPutRequest.price());
        assertThat(product.getQuantity())
                .isEqualTo(0);
        assertThat(product.getStatus())
                .isEqualTo(ProductStatus.OUT_OF_STOCK);
    }

    @Test
    void putProduct_whenProductDoesNotExist_throwsNoResourceFoundException() {
        Long productId = 999L;

        ProductPutRequest productPutRequest = createDefaultProductPutRequest();

        when(productLookupService.getProductById(productId)).thenThrow(
                new NoResourceFoundException(productNotFoundWithId(productId))
        );

        NoResourceFoundException ex = assertThrows(
                NoResourceFoundException.class,
                () -> productService.putProduct(productId, productPutRequest));

        assertThat(ex.getMessage()).isEqualTo(productNotFoundWithId(productId));

        verify(productLookupService).getProductById(productId);
        verifyNoMoreInteractions(productLookupService);
    }

    @Test
    void patchProduct_whenProductExists_returnsProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        ProductPatchRequest productPatchRequest = createProductPatchRequest(
                null,
                VALID_UPDATE_PRODUCT_DESCRIPTION,
                null,
                VALID_UPDATE_PRODUCT_QUANTITY,
                0L
        );

        when(productLookupService.getProductById(productId)).thenReturn(product);

        String originalName = product.getName();
        BigDecimal originalPrice = product.getPrice();

        ProductResponse productResponse = productService.patchProduct(productId, productPatchRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(originalName);
        assertThat(productResponse.description()).isEqualTo(productPatchRequest.description());
        assertThat(productResponse.price()).isEqualByComparingTo(originalPrice);
        assertThat(productResponse.quantity()).isEqualTo(productPatchRequest.quantity());
        assertThat(productResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).flush();
        verifyNoMoreInteractions(productRepository);
        verifyNoMoreInteractions(productLookupService);

        assertThat(product.getName())
                .isEqualTo(originalName);
        assertThat(product.getDescription())
                .isEqualTo(VALID_UPDATE_PRODUCT_DESCRIPTION);
        assertThat(product.getPrice())
                .isEqualByComparingTo(originalPrice);
        assertThat(product.getQuantity())
                .isEqualTo(VALID_UPDATE_PRODUCT_QUANTITY);
        assertThat(product.getStatus())
                .isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    void patchProduct_whenVersionMismatch_throwsProductVersionConflictException() {
        Long productId = 1L;
        Product product = createDefaultProduct(productId);
        ProductPatchRequest request = createProductPatchRequest(
                VALID_UPDATE_PRODUCT_NAME, VALID_UPDATE_PRODUCT_DESCRIPTION,
                VALID_UPDATE_PRODUCT_PRICE, VALID_UPDATE_PRODUCT_QUANTITY, 1L);

        when(productLookupService.getProductById(productId)).thenReturn(product);

        ProductVersionConflictException ex = assertThrows(
                ProductVersionConflictException.class,
                () -> productService.patchProduct(productId, request));

        assertThat(ex.getMessage()).isEqualTo(PRODUCT_HAS_BEEN_MODIFIED);
        assertThat(product.getName()).isEqualTo(VALID_PRODUCT_NAME);
        verifyNoInteractions(productRepository);
    }

    @Test
    void patchProduct_whenAllFieldsAreNull_returnsProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        ProductPatchRequest productPatchRequest = createProductPatchRequest(
                null,
                null,
                null,
                null,
                0L
        );

        String originalName = product.getName();
        String originalDescription = product.getDescription();
        BigDecimal originalPrice = product.getPrice();
        Integer originalQuantity = product.getQuantity();

        when(productLookupService.getProductById(productId)).thenReturn(product);

        ProductResponse productResponse = productService.patchProduct(productId, productPatchRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(originalName);
        assertThat(productResponse.description()).isEqualTo(originalDescription);
        assertThat(productResponse.price()).isEqualByComparingTo(originalPrice);
        assertThat(productResponse.quantity()).isEqualTo(originalQuantity);
        assertThat(productResponse.status()).isEqualTo(ProductStatus.ACTIVE);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).flush();
        verifyNoMoreInteractions(productRepository);
        verifyNoMoreInteractions(productLookupService);

        assertThat(product.getName())
                .isEqualTo(originalName);
        assertThat(product.getDescription())
                .isEqualTo(originalDescription);
        assertThat(product.getPrice())
                .isEqualByComparingTo(originalPrice);
        assertThat(product.getQuantity())
                .isEqualTo(originalQuantity);
        assertThat(product.getStatus())
                .isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    void patchProduct_whenQuantityIsZero_returnsOutOfStockProductResponse() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        ProductPatchRequest productPatchRequest = createProductPatchRequest(
                null,
                VALID_UPDATE_PRODUCT_DESCRIPTION,
                null,
                0,
                0L
        );

        when(productLookupService.getProductById(productId)).thenReturn(product);

        String originalName = product.getName();
        BigDecimal originalPrice = product.getPrice();

        ProductResponse productResponse = productService.patchProduct(productId, productPatchRequest);

        assertThat(productResponse).isNotNull();
        assertThat(productResponse.id()).isEqualTo(productId);
        assertThat(productResponse.name()).isEqualTo(originalName);
        assertThat(productResponse.description()).isEqualTo(productPatchRequest.description());
        assertThat(productResponse.price()).isEqualByComparingTo(originalPrice);
        assertThat(productResponse.quantity()).isEqualTo(0);
        assertThat(productResponse.status()).isEqualTo(ProductStatus.OUT_OF_STOCK);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).flush();
        verifyNoMoreInteractions(productRepository);
        verifyNoMoreInteractions(productLookupService);

        assertThat(product.getName())
                .isEqualTo(originalName);
        assertThat(product.getDescription())
                .isEqualTo(VALID_UPDATE_PRODUCT_DESCRIPTION);
        assertThat(product.getPrice())
                .isEqualByComparingTo(originalPrice);
        assertThat(product.getQuantity())
                .isEqualTo(0);
        assertThat(product.getStatus())
                .isEqualTo(ProductStatus.OUT_OF_STOCK);
    }

    @Test
    void patchProduct_whenProductDoesNotExist_throwsNoResourceFoundException() {
        Long productId = 999L;

        ProductPatchRequest productPatchRequest = createDefaultProductPatchRequest();

        when(productLookupService.getProductById(productId)).thenThrow(
                new NoResourceFoundException(productNotFoundWithId(productId))
        );

        NoResourceFoundException ex = assertThrows(
                NoResourceFoundException.class,
                () -> productService.patchProduct(productId, productPatchRequest));

        assertThat(ex.getMessage()).isEqualTo(productNotFoundWithId(productId));

        verify(productLookupService).getProductById(productId);
        verifyNoMoreInteractions(productLookupService);
    }

    @Test
    void deleteProduct_whenProductExists_deletesProduct() {
        Long productId = 1L;

        Product product = createDefaultProduct(productId);

        when(productLookupService.getProductById(productId))
                .thenReturn(product);

        productService.deleteProduct(productId);

        verify(productLookupService).getProductById(productId);
        verify(productRepository).delete(product);
        verifyNoMoreInteractions(productLookupService);
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void deleteProduct_whenProductDoesNotExist_throwsNoResourceFoundException() {
        Long productId = 999L;

        when(productLookupService.getProductById(productId))
                .thenThrow(new NoResourceFoundException(productNotFoundWithId(productId)));

        NoResourceFoundException ex = assertThrows(
                NoResourceFoundException.class,
                () -> productService.deleteProduct(productId)
        );

        assertThat(ex.getMessage()).isEqualTo(productNotFoundWithId(productId));

        verify(productLookupService).getProductById(productId);
        verifyNoMoreInteractions(productLookupService);
    }
}
