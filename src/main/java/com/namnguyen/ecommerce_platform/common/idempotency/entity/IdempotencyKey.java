package com.namnguyen.ecommerce_platform.common.idempotency.entity;

import com.namnguyen.ecommerce_platform.common.idempotency.dto.IdempotencyRequest;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Setter
@Getter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Table(
        name = "idempotency_keys",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_idempotency_keys_user_key",
                columnNames = {"user_id", "idempotency_key"}
        ),
        indexes = {
                @Index(name = "idx_idempotency_key_created_at", columnList = "created_at")
        }
)
public class IdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "endpoint", nullable = false)
    private String endpoint;

    @Column(name = "request_hash", nullable = false)
    private String requestHash;

    @Column(name = "response_status")
    @Setter(AccessLevel.NONE)
    private Integer responseStatus;

    @Column(name = "response_body")
    @Setter(AccessLevel.NONE)
    private String responseBody;

    @Column(name = "created_at", nullable = false)
    @Setter(AccessLevel.NONE)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public static IdempotencyKey claim(IdempotencyRequest idempotencyRequest) {
        return IdempotencyKey
                .builder()
                .userId(idempotencyRequest.userId())
                .endpoint(idempotencyRequest.endpoint())
                .idempotencyKey(idempotencyRequest.idempotencyKey())
                .requestHash(idempotencyRequest.requestHash())
                .build();
    }

    public void complete(int responseStatus, String responseBody) {
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
    }
}
