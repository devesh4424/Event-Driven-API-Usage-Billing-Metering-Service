package com.example.billing.scheduler;

import com.example.billing.domain.entity.Customer;
import com.example.billing.domain.entity.MonthlyUsage;
import com.example.billing.domain.entity.UsageEvent;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.MonthlyUsageRepository;
import com.example.billing.repository.UsageEventRepository;
import com.example.billing.service.QuotaService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class UsageAggregationJob {

    private final UsageEventRepository usageEventRepository;
    private final MonthlyUsageRepository monthlyUsageRepository;
    private final CustomerRepository customerRepository;
    private final QuotaService quotaService;
    private final ObjectMapper objectMapper;

    private static final int BATCH_SIZE = 1000;

    /**
     * Aggregate unprocessed usage events every 5 minutes
     */
    @Scheduled(cron = "${app.usage.aggregation-cron:0 */5 * * * *}")
    @Transactional
    public void aggregateUsageEvents() {
        log.info("Starting usage aggregation job");
        long startTime = System.currentTimeMillis();

        int totalProcessed = 0;
        Page<UsageEvent> page;

        do {
            page = usageEventRepository.findUnprocessedEvents(PageRequest.of(0, BATCH_SIZE));
            if (page.isEmpty()) {
                break;
            }

            Map<String, List<UsageEvent>> eventsByCustomerAndPeriod = page.getContent().stream()
                    .collect(Collectors.groupingBy(event -> 
                            event.getCustomer().getId() + ":" + event.getBillingPeriod()));

            for (Map.Entry<String, List<UsageEvent>> entry : eventsByCustomerAndPeriod.entrySet()) {
                processEventBatch(entry.getValue());
            }

            List<UUID> processedIds = page.getContent().stream()
                    .map(UsageEvent::getId)
                    .collect(Collectors.toList());
            usageEventRepository.markAsProcessed(processedIds);

            totalProcessed += page.getNumberOfElements();

        } while (page.hasNext());

        long duration = System.currentTimeMillis() - startTime;
        log.info("Usage aggregation completed. Processed {} events in {} ms", totalProcessed, duration);
    }

    private void processEventBatch(List<UsageEvent> events) {
        if (events.isEmpty()) return;

        UsageEvent firstEvent = events.get(0);
        Customer customer = firstEvent.getCustomer();
        String billingPeriod = firstEvent.getBillingPeriod();

        MonthlyUsage monthlyUsage = monthlyUsageRepository
                .findByCustomerIdAndBillingPeriodForUpdate(customer.getId(), billingPeriod)
                .orElseGet(() -> createMonthlyUsage(customer, billingPeriod));

        // Aggregate metrics
        long totalUnits = events.stream().mapToLong(UsageEvent::getUnits).sum();
        long successfulRequests = events.stream()
                .filter(e -> e.getStatusCode() != null && e.getStatusCode() >= 200 && e.getStatusCode() < 300)
                .count();
        long failedRequests = events.size() - successfulRequests;

        double avgResponseTime = events.stream()
                .filter(e -> e.getResponseTimeMs() != null)
                .mapToInt(UsageEvent::getResponseTimeMs)
                .average()
                .orElse(0.0);

        // Update monthly usage
        monthlyUsage.setTotalUnits(monthlyUsage.getTotalUnits() + totalUnits);
        monthlyUsage.setTotalRequests(monthlyUsage.getTotalRequests() + events.size());
        monthlyUsage.setSuccessfulRequests(monthlyUsage.getSuccessfulRequests() + successfulRequests);
        monthlyUsage.setFailedRequests(monthlyUsage.getFailedRequests() + failedRequests);
        monthlyUsage.setAvgResponseTimeMs(avgResponseTime);
        monthlyUsage.calculateOverage();

        // Aggregate by endpoint
        Map<String, Long> endpointUsage = events.stream()
                .collect(Collectors.groupingBy(UsageEvent::getEndpoint, Collectors.summingLong(UsageEvent::getUnits)));
        try {
            monthlyUsage.setUsageByEndpoint(objectMapper.writeValueAsString(endpointUsage));
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize endpoint usage", e);
        }

        monthlyUsageRepository.save(monthlyUsage);

        // Sync Redis quota
        quotaService.setQuotaUsage(customer.getId(), billingPeriod, monthlyUsage.getTotalUnits());
    }

    private MonthlyUsage createMonthlyUsage(Customer customer, String billingPeriod) {
        return MonthlyUsage.builder()
                .customer(customer)
                .billingPeriod(billingPeriod)
                .quotaLimit(customer.getPlan().getMonthlyQuota())
                .totalUnits(0L)
                .totalRequests(0L)
                .successfulRequests(0L)
                .failedRequests(0L)
                .overageUnits(0L)
                .build();
    }

    /**
     * Sync Redis counters with database every hour
     */
    @Scheduled(cron = "0 0 * * * *")
    public void syncRedisWithDatabase() {
        log.info("Syncing Redis counters with database");
        String currentPeriod = YearMonth.from(Instant.now().atOffset(ZoneOffset.UTC)).toString();

        List<MonthlyUsage> usageRecords = monthlyUsageRepository.findByBillingPeriod(currentPeriod);
        for (MonthlyUsage usage : usageRecords) {
            quotaService.setQuotaUsage(usage.getCustomer().getId(), currentPeriod, usage.getTotalUnits());
        }

        log.info("Synced {} customer quotas to Redis", usageRecords.size());
    }
}
