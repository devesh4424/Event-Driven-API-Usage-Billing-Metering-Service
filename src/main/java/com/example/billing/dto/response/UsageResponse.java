package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UsageResponse {

    private UUID customerId;
    private String billingPeriod;
    private Long totalUnits;
    private Long totalRequests;
    private Long quotaLimit;
    private Long overageUnits;
    private Double usagePercentage;
    private Long successfulRequests;
    private Long failedRequests;
    private Double avgResponseTimeMs;
    private Map<String, EndpointUsage> usageByEndpoint;
    private List<DailyUsage> dailyUsage;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EndpointUsage {
        private String endpoint;
        private Long requests;
        private Long units;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyUsage {
        private String date;
        private Long requests;
        private Long units;
    }
}
