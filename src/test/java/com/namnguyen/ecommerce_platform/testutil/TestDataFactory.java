    package com.namnguyen.ecommerce_platform.testutil;

    import com.namnguyen.ecommerce_platform.auth.dto.LoginRequest;
    import com.namnguyen.ecommerce_platform.auth.dto.RegisterRequest;
    import com.namnguyen.ecommerce_platform.cart.dto.CartItemRequest;
    import com.namnguyen.ecommerce_platform.cart.entity.Cart;
    import com.namnguyen.ecommerce_platform.cart.entity.CartItem;
    import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
    import com.namnguyen.ecommerce_platform.common.idempotency.entity.IdempotencyKey;
    import com.namnguyen.ecommerce_platform.order.dto.CreateOrderItemRequest;
    import com.namnguyen.ecommerce_platform.order.entity.Order;
    import com.namnguyen.ecommerce_platform.order.entity.OrderItem;
    import com.namnguyen.ecommerce_platform.order.enums.OrderStatus;
    import com.namnguyen.ecommerce_platform.payment.dto.PaymentResponse;
    import com.namnguyen.ecommerce_platform.payment.entity.Payment;
    import com.namnguyen.ecommerce_platform.payment.enums.PaymentMethod;
    import com.namnguyen.ecommerce_platform.payment.enums.PaymentStatus;
    import com.namnguyen.ecommerce_platform.product.dto.ProductCreateRequest;
    import com.namnguyen.ecommerce_platform.product.dto.ProductPatchRequest;
    import com.namnguyen.ecommerce_platform.product.dto.ProductPutRequest;
    import com.namnguyen.ecommerce_platform.product.entity.Product;
    import com.namnguyen.ecommerce_platform.user.dto.UserCreateRequest;
    import com.namnguyen.ecommerce_platform.user.dto.UserPatchRequest;
    import com.namnguyen.ecommerce_platform.user.dto.UserPutRequest;
    import com.namnguyen.ecommerce_platform.user.entity.User;
    import com.namnguyen.ecommerce_platform.user.enums.Role;
    import org.springframework.http.HttpStatus;

    import java.math.BigDecimal;
    import java.time.LocalDateTime;
    import java.util.ArrayList;

    public final class TestDataFactory {

        public static final String LOGIN_URI = "/api/auth/login";
        public static final String CART_URI = "/api/cart";
        public static final String CART_ITEM_URI = "/api/cart/items";
        public static final String ORDER_URI = "/api/orders";
        public static final String CHECKOUT_URI = "/api/orders/checkout";
        public static final String REGISTER_URI = "/api/auth/register";
        public static final String PRODUCT_URI = "/api/products";
        public static final String USER_URI = "/api/users";

        public static final String VALID_EMAIL = "test@gmail.com";
        public static final String VALID_PASSWORD = "test123456789";
        public static final String VALID_ADMIN_EMAIL = "admin@gmail.com";
        public static final String VALID_ADMIN_PHONE_NUMBER = "6543219874";
        public static final String WRONG_PASSWORD = "wrongpassword";
        public static final String VALID_FIRST_NAME = "test";
        public static final String VALID_LAST_NAME = "user";
        public static final String VALID_PHONE_NUMBER = "1234567891";
        public static final String VALID_UPDATE_EMAIL = "testupdate@gmail.com";
        public static final String VALID_UPDATE_PASSWORD = "test1234567891";
        public static final String VALID_UPDATE_FIRST_NAME = "testupdate";
        public static final String VALID_UPDATE_LAST_NAME = "userupdate";
        public static final String VALID_UPDATE_PHONE_NUMBER = "1234567895";
        public static final String VALID_PHONE_NUMBER_WITH_PLUS = "+1234567891";
        public static final String VALID_PRODUCT_NAME = "Test Product";
        public static final String VALID_PRODUCT_DESCRIPTION = "Test Product Description";
        public static final BigDecimal VALID_PRODUCT_PRICE = BigDecimal.valueOf(10.99);
        public static final Integer VALID_PRODUCT_QUANTITY = 50;
        public static final String VALID_UPDATE_PRODUCT_NAME = "Test Product update";
        public static final String VALID_UPDATE_PRODUCT_DESCRIPTION = "Test Product Description update";
        public static final BigDecimal VALID_UPDATE_PRODUCT_PRICE = BigDecimal.valueOf(20.99);
        public static final Integer VALID_UPDATE_PRODUCT_QUANTITY = 20;
        public static final String VALID_IDEMPOTENCY_KEY = "idempotency_key";
        public static final String VALID_REQUEST_HASH = "requestHash";
        public static final String VALID_RESPONSE_BODY = "{responseBody}";

        public static final String INVALID_ID = "test";
        public static final String INVALID_EMAIL = "testgmail.com";
        public static final String INVALID_PASSWORD_LESS_THAN_EIGHT = "a".repeat(7);
        public static final String INVALID_PASSWORD_MORE_THAN_FIFTY = "a".repeat(51);
        public static final String INVALID_PHONE_NUMBER_LESS_THAN_TEN = "1".repeat(9);
        public static final String INVALID_PHONE_NUMBER_MORE_THAN_FIFTEEN = "1".repeat(16);
        public static final String INVALID_PHONE_NUMBER_WITH_MINUS = "-1234567891";
        public static final String INVALID_PRODUCT_NAME_MORE_THAN_LIMIT = "a".repeat(101);
        public static final String INVALID_PRODUCT_DESCRIPTION_MORE_THAN_LIMIT = "a".repeat(1001);
        public static final String INVALID_PRODUCT_DESCRIPTION_LESS_THAN_LIMIT = "test";
        public static final BigDecimal INVALID_PRODUCT_PRICE_ZERO = BigDecimal.ZERO;
        public static final Integer INVALID_PRODUCT_NEGATIVE_QUANTITY = -1;
        public static final String INVALID_ENUM_VALUE = "TESTING";

        public static final String ENCODED_PASSWORD = "encodedPassword";
        public static final String ENCODED_UPDATE_PASSWORD = "encodedPasswordUpdate";
        public static final String MOCK_JWT_TOKEN = "fake-jwt-token";

        private TestDataFactory() {
        }

        public static String productUri(Long productId) {
            return PRODUCT_URI + "/" + productId;
        }

        public static String productUri(String productId) {
            return PRODUCT_URI + "/" + productId;
        }

        public static String userUri(Long userId) {
            return USER_URI + "/" + userId;
        }

        public static String userUri(String userId) {
            return USER_URI + "/" + userId;
        }

        public static String orderUri(Long orderId) {
            return ORDER_URI + "/" + orderId;
        }

        public static String cancelOrderUri(Long orderId) {
            return ORDER_URI + "/" + orderId + "/cancel";
        }

        public static String cancelOrderUri(String orderId) {
            return ORDER_URI + "/" + orderId + "/cancel";
        }

        public static String orderUri(String orderId) {
            return ORDER_URI + "/" + orderId;
        }

        public static String paymentUri(Long orderId) {
            return orderUri(orderId) + "/payments";
        }

        public static String paymentConfirmUri(Long orderId) {
            return orderUri(orderId) + "/payments/confirm";
        }

        public static String paymentConfirmUri(String orderId) {
            return orderUri(orderId) + "/payments/confirm";
        }

        public static String paymentUri(String orderId) {
            return orderUri(orderId) + "/payments";
        }

        public static String cartItemUri(Long productId) {
            return CART_ITEM_URI + "/" + productId;
        }

        public static String cartItemUri(String productId) {
            return CART_ITEM_URI + "/" + productId;
        }

        public static User createUser(
                Long userId,
                String email,
                String passwordHash,
                String firstName,
                String lastName,
                String phoneNumber,
                Role role
        ) {
            User user = new User();
            user.setId(userId);
            user.setEmail(email);
            user.setPasswordHash(passwordHash);
            user.setFirstName(firstName);
            user.setLastName(lastName);
            user.setPhoneNumber(phoneNumber);
            user.setRole(role);

            return user;
        }

        public static User createDefaultUser(
                Long userId
        ) {
            User user = new User();
            user.setId(userId);
            user.setEmail(VALID_EMAIL);
            user.setPasswordHash(ENCODED_PASSWORD);
            user.setFirstName(VALID_FIRST_NAME);
            user.setLastName(VALID_LAST_NAME);
            user.setPhoneNumber(VALID_PHONE_NUMBER);
            user.setRole(Role.CUSTOMER);

            return user;
        }

        public static UserCreateRequest createDefaultUserCreateRequest() {
            return new UserCreateRequest(
                    VALID_EMAIL,
                    VALID_PASSWORD,
                    VALID_FIRST_NAME,
                    VALID_LAST_NAME,
                    VALID_PHONE_NUMBER
            );
        }

        public static UserPutRequest createDefaultUserPutRequest() {
            return new UserPutRequest(
                    VALID_UPDATE_EMAIL,
                    VALID_UPDATE_PASSWORD,
                    VALID_UPDATE_FIRST_NAME,
                    VALID_UPDATE_LAST_NAME,
                    VALID_UPDATE_PHONE_NUMBER
            );
        }

        public static UserPutRequest createUserPutRequest(
                String email,
                String password,
                String firstName,
                String lastName,
                String phoneNumber
        ) {
            return new UserPutRequest(
                    email,
                    password,
                    firstName,
                    lastName,
                    phoneNumber
            );
        }

        public static UserPatchRequest createDefaultUserPatchRequest() {
            return new UserPatchRequest(
                    VALID_UPDATE_EMAIL,
                    VALID_UPDATE_PASSWORD,
                    VALID_UPDATE_FIRST_NAME,
                    VALID_UPDATE_LAST_NAME,
                    VALID_UPDATE_PHONE_NUMBER
            );
        }

        public static UserPatchRequest createUserPatchRequest(
                String email,
                String password,
                String firstName,
                String lastName,
                String phoneNumber
        ) {
            return new UserPatchRequest(
                    email,
                    password,
                    firstName,
                    lastName,
                    phoneNumber
            );
        }

        public static Product createProduct(
                Long productId,
                String name,
                String description,
                BigDecimal price,
                Integer quantity,
                Long version
        ) {
            Product product = new Product();
            product.setId(productId);
            product.setName(name);
            product.setDescription(description);
            product.setPrice(price);
            product.setQuantity(quantity);
            product.updateStatusBasedOnQuantity();
            product.setVersion(version);
            return product;
        }

        public static Product createDefaultProduct(Long productId) {
            return createProduct(
                    productId,
                    VALID_PRODUCT_NAME,
                    VALID_PRODUCT_DESCRIPTION,
                    VALID_PRODUCT_PRICE,
                    VALID_PRODUCT_QUANTITY,
                    0L
            );
        }

        public static CartItem createCartItem(
                Long cartItemId,
                Cart cart,
                Product product,
                Integer quantity
        ) {
            CartItem item = new CartItem();
            item.setId(cartItemId);
            item.setCart(cart);
            item.setProduct(product);
            item.setQuantity(quantity);
            return item;
        }

        public static Cart createCart(Long cartId, User user) {
            Cart cart = new Cart();
            cart.setId(cartId);
            cart.setUser(user);
            cart.setItems(new ArrayList<>());
            return cart;
        }

        public static Cart createCartWithItem(
                Long cartId,
                User user,
                Product product,
                Integer quantity
        ) {
            Cart cart = createCart(cartId, user);

            CartItem item = createCartItem(
                    1L,
                    cart,
                    product,
                    quantity
            );

            cart.addItem(item);

            return cart;
        }

        public static Order createOrder(
                Long orderId,
                BigDecimal total,
                OrderStatus status,
                User user
        ) {
            return Order.builder()
                    .id(orderId)
                    .total(total)
                    .status(status)
                    .user(user)
                    .build();
        }

        public static OrderItem createOrderItem(
                Long orderItemId,
                Order order,
                Product product,
                Integer quantity,
                BigDecimal price
        ) {
            return OrderItem.builder()
                    .id(orderItemId)
                    .order(order)
                    .product(product)
                    .quantity(quantity)
                    .price(price)
                    .build();
        }

        public static Payment createPayment(
                Long paymentId,
                PaymentMethod method,
                PaymentStatus status,
                Order order,
                BigDecimal amount
        ) {
            return Payment.builder()
                    .id(paymentId)
                    .paymentMethod(method)
                    .paymentStatus(status)
                    .order(order)
                    .amount(amount)
                    .build();
        }

        public static RegisterRequest createDefaultRegisterRequest() {
            return new RegisterRequest(
                    VALID_EMAIL,
                    VALID_PASSWORD,
                    VALID_FIRST_NAME,
                    VALID_LAST_NAME,
                    VALID_PHONE_NUMBER
            );
        }

        public static RegisterRequest createRegisterRequest(
                String email,
                String password,
                String firstName,
                String lastName,
                String phoneNumber
        ) {
            return new RegisterRequest(
                    email,
                    password,
                    firstName,
                    lastName,
                    phoneNumber
            );
        }

        public static LoginRequest createDefaultLoginRequest() {
            return new LoginRequest(
                    VALID_EMAIL,
                    VALID_PASSWORD
            );
        }

        public static LoginRequest createLoginRequest(
                String email,
                String password
        ) {
            return new LoginRequest(
                    email,
                    password
            );
        }

        public static ProductCreateRequest createDefaultProductCreateRequest() {
            return new ProductCreateRequest(
                    VALID_PRODUCT_NAME,
                    VALID_PRODUCT_DESCRIPTION,
                    VALID_PRODUCT_PRICE,
                    VALID_PRODUCT_QUANTITY
            );
        }

        public static ProductCreateRequest createProductCreateRequest(
                String productName,
                String productDescription,
                BigDecimal productPrice,
                int productQuantity
        ) {
            return new ProductCreateRequest(
                    productName,
                    productDescription,
                    productPrice,
                    productQuantity
            );
        }

        public static ProductPutRequest createProductPutRequest(
                String productName,
                String productDescription,
                BigDecimal productPrice,
                int productQuantity,
                Long version
        ) {
            return new ProductPutRequest(
                    productName,
                    productDescription,
                    productPrice,
                    productQuantity,
                    version
            );
        }

        public static ProductPutRequest createDefaultProductPutRequest() {
            return new ProductPutRequest(
                    VALID_UPDATE_PRODUCT_NAME,
                    VALID_UPDATE_PRODUCT_DESCRIPTION,
                    VALID_UPDATE_PRODUCT_PRICE,
                    VALID_UPDATE_PRODUCT_QUANTITY,
                    0L
            );
        }

        public static ProductPatchRequest createDefaultProductPatchRequest() {
            return new ProductPatchRequest(
                    VALID_UPDATE_PRODUCT_NAME,
                    VALID_UPDATE_PRODUCT_DESCRIPTION,
                    VALID_UPDATE_PRODUCT_PRICE,
                    VALID_UPDATE_PRODUCT_QUANTITY,
                    0L
            );
        }

        public static ProductPatchRequest createProductPatchRequest(
                String productName,
                String productDescription,
                BigDecimal productPrice,
                Integer productQuantity,
                Long version
        ) {
            return new ProductPatchRequest(
                    productName,
                    productDescription,
                    productPrice,
                    productQuantity,
                    version
            );
        }

        public static CartItemRequest createCartItemRequest(
                Long productId,
                int quantity

        ) {
            return new CartItemRequest(
                    productId,
                    quantity
            );
        }

        public static CreateOrderItemRequest createOrderItemRequest(
                Long productId, int quantity)
        {
            return new CreateOrderItemRequest(
                    productId,
                    quantity
            );
        }

        public static OrderItem createOrderItem(
                Order order,
                Product product,
                int quantity,
                BigDecimal price
        ) {
            return OrderItem
                    .builder()
                    .order(order)
                    .product(product)
                    .quantity(quantity)
                    .price(price)
                    .build();
        }

        public static PaymentResponse createDefaultPaymentResponse(Long orderId) {
            return new PaymentResponse(
                    1L,
                    orderId,
                    BigDecimal.valueOf(10.99),
                    PaymentMethod.CARD,
                    PaymentStatus.SUCCESS,
                    LocalDateTime.now(),
                    LocalDateTime.now()
            );
        }

        public static IdempotencyRequest createDefaultIdempotencyRequest() {
            return new IdempotencyRequest(
                    1L,
                    VALID_IDEMPOTENCY_KEY,
                    ORDER_URI,
                    VALID_REQUEST_HASH
            );
        }

        public static IdempotencyRequest createIdempotencyRequest(
                Long userid,
                String idempotencyKey,
                String uri,
                String requestHash
        ) {
            return new IdempotencyRequest(
                    userid,
                    idempotencyKey,
                    uri,
                    requestHash
            );
        }
    }
