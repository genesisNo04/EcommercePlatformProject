package com.namnguyen.ecommerce_platform.payment.dto;

import com.namnguyen.ecommerce_platform.payment.enums.PaymentMethod;

public record PaymentFingerprint(Long orderId, PaymentMethod paymentMethod) {}
