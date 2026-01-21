package com.example.billing.service;

import com.example.billing.domain.entity.Customer;
import com.example.billing.domain.entity.Plan;
import com.example.billing.dto.response.QuotaStatusResponse;
import com.example.billing.exception.CustomerNotFoundException;
import com.example.billing.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class QuotaService {

    private final RedisTemplate<String, String> redisTemplate;
    private final CustomerRepository customerRepository;

    @Value("${app.quota.soft-limit-percentage:90}")
    private int softLimitPercentage;

    @Value("${app.quota.redis-key-prefix:quota:}")
    private String redisKeyPrefix;

    @Value("${app.quota.ttl-seconds:2678400}")
    private long ttlSeconds;

    private static final String QUOTA_KEY_FORMAT = "%s%s:%s";

    /**
     * Check quota and increment usage atomically
     * Returns true if within quota, false if exceeded
     */
    public boolean checkAndIncrementQuota(UUID customerId, long units) {
        Customer customer = customerRepository.findByIdWithPlan(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + customerId));

        String billingPeriod = getCurrentBillingPeriod();
        String quotaKey = getQuotaKey(customerId, billingPeriod);
        Plan plan = customer.getPlan();

        Long currentUsage = redisTemplate.opsForValue().increment(quotaKey, units);
        if (currentUsage != null && currentUsage.equals(units)) {
            // First increment - set TTL
            redisTemplate.expire(quotaKey, Duration.ofSeconds(ttlSeconds));
        }

        // Check hard limit
        if (plan.getMonthlyQuota() > 0 && currentUsage != null && currentUsage > plan.getMonthlyQuota()) {
            // Allow overage but return false to signal limit exceeded
            log.warn("Hard quota limit exceeded for customer: {} ({}/{})", 
                    customerId, currentUsage, plan.getMonthlyQuota());
            return false;
        }

        // Check soft limit for warnings
        if (currentUsage != null) {
            double usagePercentage = (double) currentUsage / plan.getMonthlyQuota() * 100;
            if (usagePercentage >= softLimitPercentage && usagePercentage < 100) {
                log.info("Soft quota limit reached for customer: {} ({}%)", customerId, usagePercentage);
                // Could trigger webhook here
            }
        }

        return true;
    }

    /**
     * Get current quota status for a customer
     */
    public QuotaStatusResponse getQuotaStatus(UUID customerId) {
        Customer customer = customerRepository.findByIdWithPlan(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + customerId));

        String billingPeriod = getCurrentBillingPeriod();
        String quotaKey = getQuotaKey(customerId, billingPeriod);
        Plan plan = customer.getPlan();

        String usageStr = redisTemplate.opsForValue().get(quotaKey);
        long usedUnits = usageStr != null ? Long.parseLong(usageStr) : 0;

        long quotaLimit = plan.getMonthlyQuota();
        long remainingUnits = Math.max(0, quotaLimit - usedUnits);
        double usagePercentage = quotaLimit > 0 ? (double) usedUnits / quotaLimit * 100 : 0;

        boolean softLimitReached = usagePercentage >= softLimitPercentage;
        boolean hardLimitReached = usedUnits >= quotaLimit;

        String status;
        if (hardLimitReached) {
            status = "EXCEEDED";
        } else if (softLimitReached) {
            status = "WARNING";
        } else {
            status = "OK";
        }

        return QuotaStatusResponse.builder()
                .customerId(customerId)
                .billingPeriod(billingPeriod)
                .usedUnits(usedUnits)
                .quotaLimit(quotaLimit)
                .remainingUnits(remainingUnits)
                .usagePercentage(usagePercentage)
                .softLimitReached(softLimitReached)
                .hardLimitReached(hardLimitReached)
                .status(status)
                .planName(plan.getName())
                .build();
    }

    /**
     * Get current usage from Redis
     */
    public long getCurrentUsage(UUID customerId) {
        String billingPeriod = getCurrentBillingPeriod();
        String quotaKey = getQuotaKey(customerId, billingPeriod);
        String usageStr = redisTemplate.opsForValue().get(quotaKey);
        return usageStr != null ? Long.parseLong(usageStr) : 0;
    }

    /**
     * Reset quota for a customer (for testing or admin purposes)
     */
    public void resetQuota(UUID customerId) {
        String billingPeriod = getCurrentBillingPeriod();
        String quotaKey = getQuotaKey(customerId, billingPeriod);
        redisTemplate.delete(quotaKey);
        log.info("Quota reset for customer: {} period: {}", customerId, billingPeriod);
    }

    /**
     * Set quota usage (for syncing from database)
     */
    public void setQuotaUsage(UUID customerId, String billingPeriod, long units) {
        String quotaKey = getQuotaKey(customerId, billingPeriod);
        redisTemplate.opsForValue().set(quotaKey, String.valueOf(units), ttlSeconds, TimeUnit.SECONDS);
        log.debug("Quota set for customer: {} period: {} units: {}", customerId, billingPeriod, units);
    }

    private String getQuotaKey(UUID customerId, String billingPeriod) {
        return String.format(QUOTA_KEY_FORMAT, redisKeyPrefix, customerId, billingPeriod);
    }

    private String getCurrentBillingPeriod() {
        YearMonth yearMonth = YearMonth.from(Instant.now().atOffset(ZoneOffset.UTC));
        return yearMonth.toString();
    }
}
