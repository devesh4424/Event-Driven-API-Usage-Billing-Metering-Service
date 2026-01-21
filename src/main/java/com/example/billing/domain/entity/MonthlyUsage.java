package com.example.billing.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "monthly_usage", indexes = {
        @Index(name = "idx_monthly_usage_customer_period", columnList = "customer_id, billing_period", unique = true),
        @Index(name = "idx_monthly_usage_period", columnList = "billing_period")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MonthlyUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "billing_period", nullable = false, length = 7)
    private String billingPeriod;

    @Column(name = "total_units", nullable = false)
    @Builder.Default
    private Long totalUnits = 0L;

    @Column(name = "quota_limit", nullable = false)
    private Long quotaLimit;

    @Column(name = "overage_units")
    @Builder.Default
    private Long overageUnits = 0L;

    @Column(name = "total_requests", nullable = false)
    @Builder.Default
    private Long totalRequests = 0L;

    @Column(name = "successful_requests")
    @Builder.Default
    private Long successfulRequests = 0L;

    @Column(name = "failed_requests")
    @Builder.Default
    private Long failedRequests = 0L;

    @Column(name = "usage_by_endpoint", columnDefinition = "TEXT")
    private String usageByEndpoint;

    @Column(name = "usage_by_day", columnDefinition = "TEXT")
    private String usageByDay;

    @Column(name = "peak_usage_hour")
    private Integer peakUsageHour;

    @Column(name = "avg_response_time_ms")
    private Double avgResponseTimeMs;

    @Column(nullable = false)
    @Builder.Default
    private Boolean finalized = false;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public void addUnits(long units) {
        this.totalUnits += units;
        this.totalRequests++;
        calculateOverage();
    }

    public void calculateOverage() {
        if (this.totalUnits > this.quotaLimit) {
            this.overageUnits = this.totalUnits - this.quotaLimit;
        } else {
            this.overageUnits = 0L;
        }
    }

    public double getUsagePercentage() {
        if (quotaLimit == 0) return 100.0;
        return (double) totalUnits / quotaLimit * 100;
    }

    public boolean isOverQuota() {
        return totalUnits > quotaLimit;
    }

    public void finalize() {
        this.finalized = true;
        this.finalizedAt = Instant.now();
        calculateOverage();
    }
}
