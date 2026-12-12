package com.namnguyen.ecommerce_platform.common.idempotency.retryfacade;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
@RequiredArgsConstructor
public class RetryFacade {

    private static final int MAX_ATTEMPTS = 3;
    private final ObjectMapper objectMapper;

    private String hashRequest(Object requestBody) {
        byte[] bytes = objectMapper.writeValueAsBytes(requestBody);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
