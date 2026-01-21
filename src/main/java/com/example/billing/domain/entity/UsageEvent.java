package com.example.billing.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "usage_events", indexes = {
        @Index(name = "idx_usage_event_id", columnList = "event_id", unique = true),
        @Index(name = "idx_usage_customer_timestamp", columnList = "customer_id, timestamp"),
        @Index(name = "idx_usage_api_key", columnList = "api_key_id"),
        @Index(name = "idx_usage_endpoint", columnList = "endpoint"),
        @Index(name = "idx_usage_timestamp", columnList = "timestamp"),
        @Index(name = "idx_usage_processed", columnList = "processed")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UsageEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true)
    private String eventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "api_key_id", nullable = false)
    private ApiKey apiKey;

    @Column(nullable = false)
    private String endpoint;

    @Column(nullable = false)
    @Builder.Default
    private Long units = 1L;

    @Column(nullable = false)
    private Instant timestamp;

    @Column(name = "response_time_ms")
    private Integer responseTimeMs;

    @Column(name = "status_code")
    private Integer statusCode;

    @Column(name = "request_size_bytes")
    private Long requestSizeBytes;

    @Column(name = "response_size_bytes")
    private Long responseSizeBytes;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    @Column(columnDefinition = "TEXT")
    private String metadata;

    @Column(nullable = false)
    @Builder.Default
    private Boolean processed = false;

    @Column(name = "billing_period", length = 7)
    private String billingPeriod;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public void markAsProcessed() {
        this.processed = true;
    }
}
