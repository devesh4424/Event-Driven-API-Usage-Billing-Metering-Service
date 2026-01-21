package com.example.billing.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "plans", indexes = {
        @Index(name = "idx_plan_name", columnList = "name", unique = true),
        @Index(name = "idx_plan_active", columnList = "active")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "monthly_quota", nullable = false)
    private Long monthlyQuota;

    @Column(name = "base_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "price_per_unit", nullable = false, precision = 10, scale = 6)
    private BigDecimal pricePerUnit;

    @Column(name = "overage_price_per_unit", precision = 10, scale = 6)
    private BigDecimal overagePricePerUnit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private PlanType type = PlanType.STANDARD;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "rate_limit_per_second")
    private Integer rateLimitPerSecond;

    @Column(name = "rate_limit_per_minute")
    private Integer rateLimitPerMinute;

    @Column(name = "max_api_keys")
    @Builder.Default
    private Integer maxApiKeys = 5;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public enum PlanType {
        FREE,
        STANDARD,
        PRO,
        ENTERPRISE
    }

    public BigDecimal getEffectiveOveragePrice() {
        return overagePricePerUnit != null ? overagePricePerUnit : pricePerUnit;
    }
}
