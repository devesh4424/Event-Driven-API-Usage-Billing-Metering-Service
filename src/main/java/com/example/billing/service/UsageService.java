package com.example.billing.service;

import com.example.billing.domain.entity.ApiKey;
import com.example.billing.domain.entity.Customer;
import com.example.billing.domain.entity.MonthlyUsage;
import com.example.billing.domain.entity.UsageEvent;
import com.example.billing.dto.request.UsageEventRequest;
import com.example.billing.dto.response.UsageResponse;
import com.example.billing.exception.DuplicateEventException;
import com.example.billing.exception.QuotaExceededException;
import com.example.billing.repository.MonthlyUsageRepository;
import com.example.billing.repository.UsageEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class UsageService {

    private final UsageEventRepository usageEventRepository;
    private final MonthlyUsageRepository monthlyUsageRepository;
    private final ApiKeyService apiKeyService;
    private final QuotaService quotaService;
    private final KafkaTemplate<String, UsageEventRequest> kafkaTemplate;
    private final ObjectMapper objectMapper;

    private static final String USAGE_TOPIC = "usage-events";

    /**
     * Ingest a usage event asynchronously via Kafka
     */
    public void ingestUsageAsync(UsageEventRequest request) {
        log.debug("Ingesting usage event asynchronously: {}", request.getEventId());
        kafkaTemplate.send(USAGE_TOPIC, request.getApiKey(), request);
    }

    /**
     * Process a usage event synchronously (called by Kafka consumer or directly)
     */
    @Transactional
    public void processUsageEvent(UsageEventRequest request) {
        log.debug("Processing usage event: {}", request.getEventId());

        // Idempotency check
        if (usageEventRepository.existsByEventId(request.getEventId())) {
            log.warn("Duplicate event ignored: {}", request.getEventId());
            throw new DuplicateEventException("Event already processed: " + request.getEventId());
        }

        // Validate API key and get customer
        ApiKey apiKey = apiKeyService.validateApiKey(request.getApiKey());
        Customer customer = apiKey.getCustomer();

        // Check quota before processing
        String billingPeriod = getBillingPeriod(request.getTimestamp());
        if (!quotaService.checkAndIncrementQuota(customer.getId(), request.getUnits())) {
            log.warn("Quota exceeded for customer: {}", customer.getId());
            throw new QuotaExceededException("Quota exceeded for customer: " + customer.getId());
        }

        // Create usage event
        UsageEvent usageEvent = UsageEvent.builder()
                .eventId(request.getEventId())
                .customer(customer)
                .apiKey(apiKey)
                .endpoint(request.getEndpoint())
                .units(request.getUnits())
                .timestamp(request.getTimestamp())
                .responseTimeMs(request.getResponseTimeMs())
                .statusCode(request.getStatusCode())
                .requestSizeBytes(request.getRequestSizeBytes())
                .responseSizeBytes(request.getResponseSizeBytes())
                .ipAddress(request.getIpAddress())
                .userAgent(request.getUserAgent())
                .metadata(request.getMetadata())
                .billingPeriod(billingPeriod)
                .processed(false)
                .build();

        usageEventRepository.save(usageEvent);

        // Update API key usage
        apiKeyService.updateLastUsed(apiKey.getId());

        log.debug("Usage event processed: {} for customer: {}", request.getEventId(), customer.getId());
    }

    @Transactional(readOnly = true)
    public UsageResponse getUsage(UUID customerId, String billingPeriod) {
        log.info("Getting usage for customer: {} period: {}", customerId, billingPeriod);

        MonthlyUsage monthlyUsage = monthlyUsageRepository
                .findByCustomerIdAndBillingPeriod(customerId, billingPeriod)
                .orElse(null);

        if (monthlyUsage == null) {
            // Return empty usage if no records
            return UsageResponse.builder()
                    .customerId(customerId)
                    .billingPeriod(billingPeriod)
                    .totalUnits(0L)
                    .totalRequests(0L)
                    .quotaLimit(0L)
                    .overageUnits(0L)
                    .usagePercentage(0.0)
                    .build();
        }

        Map<String, UsageResponse.EndpointUsage> endpointUsage = parseEndpointUsage(monthlyUsage.getUsageByEndpoint());
        List<UsageResponse.DailyUsage> dailyUsage = parseDailyUsage(monthlyUsage.getUsageByDay());

        return UsageResponse.builder()
                .customerId(customerId)
                .billingPeriod(billingPeriod)
                .totalUnits(monthlyUsage.getTotalUnits())
                .totalRequests(monthlyUsage.getTotalRequests())
                .quotaLimit(monthlyUsage.getQuotaLimit())
                .overageUnits(monthlyUsage.getOverageUnits())
                .usagePercentage(monthlyUsage.getUsagePercentage())
                .successfulRequests(monthlyUsage.getSuccessfulRequests())
                .failedRequests(monthlyUsage.getFailedRequests())
                .avgResponseTimeMs(monthlyUsage.getAvgResponseTimeMs())
                .usageByEndpoint(endpointUsage)
                .dailyUsage(dailyUsage)
                .build();
    }

    @Transactional(readOnly = true)
    public UsageResponse getCurrentUsage(UUID customerId) {
        String currentPeriod = getBillingPeriod(Instant.now());
        return getUsage(customerId, currentPeriod);
    }

    @Transactional(readOnly = true)
    public List<UsageResponse.EndpointUsage> getUsageByEndpoint(UUID customerId, String billingPeriod) {
        List<Object[]> results = usageEventRepository.getUsageByEndpoint(customerId, billingPeriod);
        return results.stream()
                .map(row -> UsageResponse.EndpointUsage.builder()
                        .endpoint((String) row[0])
                        .requests((Long) row[1])
                        .units((Long) row[2])
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<UsageResponse.DailyUsage> getDailyUsage(UUID customerId, String billingPeriod) {
        List<Object[]> results = usageEventRepository.getDailyUsage(customerId, billingPeriod);
        return results.stream()
                .map(row -> UsageResponse.DailyUsage.builder()
                        .date(row[0].toString())
                        .requests(((Number) row[1]).longValue())
                        .units(((Number) row[2]).longValue())
                        .build())
                .collect(Collectors.toList());
    }

    public String getBillingPeriod(Instant timestamp) {
        YearMonth yearMonth = YearMonth.from(timestamp.atOffset(ZoneOffset.UTC));
        return yearMonth.toString();
    }

    private Map<String, UsageResponse.EndpointUsage> parseEndpointUsage(String json) {
        if (json == null || json.isEmpty()) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, UsageResponse.EndpointUsage>>() {});
        } catch (JsonProcessingException e) {
            log.error("Error parsing endpoint usage", e);
            return new HashMap<>();
        }
    }

    private List<UsageResponse.DailyUsage> parseDailyUsage(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<UsageResponse.DailyUsage>>() {});
        } catch (JsonProcessingException e) {
            log.error("Error parsing daily usage", e);
            return new ArrayList<>();
        }
    }
}
