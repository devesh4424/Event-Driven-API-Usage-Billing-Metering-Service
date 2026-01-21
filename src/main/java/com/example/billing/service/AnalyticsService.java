package com.example.billing.service;

import com.example.billing.domain.entity.MonthlyUsage;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.InvoiceRepository;
import com.example.billing.repository.MonthlyUsageRepository;
import com.example.billing.repository.UsageEventRepository;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnalyticsService {

    private final UsageEventRepository usageEventRepository;
    private final MonthlyUsageRepository monthlyUsageRepository;
    private final CustomerRepository customerRepository;
    private final InvoiceRepository invoiceRepository;

    @Transactional(readOnly = true)
    public PlatformMetrics getPlatformMetrics(String billingPeriod) {
        Long totalUnits = monthlyUsageRepository.getTotalUnitsByPeriod(billingPeriod);
        Long activeCustomers = monthlyUsageRepository.countActiveCustomersByPeriod(billingPeriod);
        BigDecimal totalRevenue = invoiceRepository.getTotalRevenueByPeriod(billingPeriod);
        Long invoiceCount = invoiceRepository.countByBillingPeriod(billingPeriod);

        return PlatformMetrics.builder()
                .billingPeriod(billingPeriod)
                .totalUnits(totalUnits != null ? totalUnits : 0L)
                .activeCustomers(activeCustomers != null ? activeCustomers : 0L)
                .totalRevenue(totalRevenue != null ? totalRevenue : BigDecimal.ZERO)
                .invoiceCount(invoiceCount != null ? invoiceCount : 0L)
                .build();
    }

    @Transactional(readOnly = true)
    public List<CustomerUsageSummary> getTopCustomersByUsage(String billingPeriod, int limit) {
        List<MonthlyUsage> topUsage = monthlyUsageRepository.findTopUsageByPeriod(billingPeriod);
        
        return topUsage.stream()
                .limit(limit)
                .map(usage -> CustomerUsageSummary.builder()
                        .customerId(usage.getCustomer().getId())
                        .customerName(usage.getCustomer().getName())
                        .customerEmail(usage.getCustomer().getEmail())
                        .planName(usage.getCustomer().getPlan().getName())
                        .totalUnits(usage.getTotalUnits())
                        .quotaLimit(usage.getQuotaLimit())
                        .usagePercentage(usage.getUsagePercentage())
                        .overageUnits(usage.getOverageUnits())
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<CustomerUsageSummary> getOverQuotaCustomers(String billingPeriod) {
        List<MonthlyUsage> overQuota = monthlyUsageRepository.findOverQuotaByPeriod(billingPeriod);
        
        return overQuota.stream()
                .map(usage -> CustomerUsageSummary.builder()
                        .customerId(usage.getCustomer().getId())
                        .customerName(usage.getCustomer().getName())
                        .customerEmail(usage.getCustomer().getEmail())
                        .planName(usage.getCustomer().getPlan().getName())
                        .totalUnits(usage.getTotalUnits())
                        .quotaLimit(usage.getQuotaLimit())
                        .usagePercentage(usage.getUsagePercentage())
                        .overageUnits(usage.getOverageUnits())
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public CustomerAnalytics getCustomerAnalytics(UUID customerId) {
        List<MonthlyUsage> usageHistory = monthlyUsageRepository.findByCustomerIdOrderByPeriodDesc(customerId);
        
        List<MonthlyUsageTrend> trends = usageHistory.stream()
                .map(usage -> MonthlyUsageTrend.builder()
                        .billingPeriod(usage.getBillingPeriod())
                        .totalUnits(usage.getTotalUnits())
                        .quotaLimit(usage.getQuotaLimit())
                        .usagePercentage(usage.getUsagePercentage())
                        .overageUnits(usage.getOverageUnits())
                        .build())
                .collect(Collectors.toList());

        // Calculate averages
        double avgUsage = usageHistory.stream()
                .mapToLong(MonthlyUsage::getTotalUnits)
                .average()
                .orElse(0.0);

        long maxUsage = usageHistory.stream()
                .mapToLong(MonthlyUsage::getTotalUnits)
                .max()
                .orElse(0L);

        return CustomerAnalytics.builder()
                .customerId(customerId)
                .monthlyTrends(trends)
                .averageMonthlyUsage(avgUsage)
                .maxMonthlyUsage(maxUsage)
                .totalMonths(usageHistory.size())
                .build();
    }

    @Transactional(readOnly = true)
    public List<RevenueByPeriod> getRevenueHistory() {
        List<Object[]> results = invoiceRepository.getRevenueByPeriod();
        
        return results.stream()
                .map(row -> RevenueByPeriod.builder()
                        .billingPeriod((String) row[0])
                        .invoiceCount(((Number) row[1]).longValue())
                        .totalRevenue((BigDecimal) row[2])
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<EndpointUsageStats> getTopEndpoints(UUID customerId, String billingPeriod, int limit) {
        List<Object[]> results = usageEventRepository.getUsageByEndpoint(customerId, billingPeriod);
        
        return results.stream()
                .limit(limit)
                .map(row -> EndpointUsageStats.builder()
                        .endpoint((String) row[0])
                        .requestCount(((Number) row[1]).longValue())
                        .totalUnits(((Number) row[2]).longValue())
                        .build())
                .collect(Collectors.toList());
    }

    private String getCurrentBillingPeriod() {
        YearMonth yearMonth = YearMonth.from(Instant.now().atOffset(ZoneOffset.UTC));
        return yearMonth.toString();
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class PlatformMetrics {
        private String billingPeriod;
        private Long totalUnits;
        private Long activeCustomers;
        private BigDecimal totalRevenue;
        private Long invoiceCount;
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class CustomerUsageSummary {
        private UUID customerId;
        private String customerName;
        private String customerEmail;
        private String planName;
        private Long totalUnits;
        private Long quotaLimit;
        private Double usagePercentage;
        private Long overageUnits;
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class CustomerAnalytics {
        private UUID customerId;
        private List<MonthlyUsageTrend> monthlyTrends;
        private Double averageMonthlyUsage;
        private Long maxMonthlyUsage;
        private Integer totalMonths;
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class MonthlyUsageTrend {
        private String billingPeriod;
        private Long totalUnits;
        private Long quotaLimit;
        private Double usagePercentage;
        private Long overageUnits;
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class RevenueByPeriod {
        private String billingPeriod;
        private Long invoiceCount;
        private BigDecimal totalRevenue;
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class EndpointUsageStats {
        private String endpoint;
        private Long requestCount;
        private Long totalUnits;
    }
}
