package com.example.billing.controller;

import com.example.billing.dto.response.ApiResponse;
import com.example.billing.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/analytics")
@RequiredArgsConstructor
@Tag(name = "Analytics", description = "Usage analytics and reporting APIs")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/platform")
    @Operation(summary = "Get platform-wide metrics")
    public ResponseEntity<ApiResponse<AnalyticsService.PlatformMetrics>> getPlatformMetrics(
            @RequestParam(required = false) String billingPeriod) {
        String period = billingPeriod != null ? billingPeriod : getCurrentBillingPeriod();
        AnalyticsService.PlatformMetrics metrics = analyticsService.getPlatformMetrics(period);
        return ResponseEntity.ok(ApiResponse.success(metrics));
    }

    @GetMapping("/top-customers")
    @Operation(summary = "Get top customers by usage")
    public ResponseEntity<ApiResponse<List<AnalyticsService.CustomerUsageSummary>>> getTopCustomers(
            @RequestParam(required = false) String billingPeriod,
            @RequestParam(defaultValue = "10") int limit) {
        String period = billingPeriod != null ? billingPeriod : getCurrentBillingPeriod();
        List<AnalyticsService.CustomerUsageSummary> customers = analyticsService.getTopCustomersByUsage(period, limit);
        return ResponseEntity.ok(ApiResponse.success(customers));
    }

    @GetMapping("/over-quota")
    @Operation(summary = "Get customers over quota")
    public ResponseEntity<ApiResponse<List<AnalyticsService.CustomerUsageSummary>>> getOverQuotaCustomers(
            @RequestParam(required = false) String billingPeriod) {
        String period = billingPeriod != null ? billingPeriod : getCurrentBillingPeriod();
        List<AnalyticsService.CustomerUsageSummary> customers = analyticsService.getOverQuotaCustomers(period);
        return ResponseEntity.ok(ApiResponse.success(customers));
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "Get customer analytics with historical trends")
    public ResponseEntity<ApiResponse<AnalyticsService.CustomerAnalytics>> getCustomerAnalytics(
            @PathVariable UUID customerId) {
        AnalyticsService.CustomerAnalytics analytics = analyticsService.getCustomerAnalytics(customerId);
        return ResponseEntity.ok(ApiResponse.success(analytics));
    }

    @GetMapping("/customer/{customerId}/endpoints")
    @Operation(summary = "Get top endpoints for a customer")
    public ResponseEntity<ApiResponse<List<AnalyticsService.EndpointUsageStats>>> getTopEndpoints(
            @PathVariable UUID customerId,
            @RequestParam(required = false) String billingPeriod,
            @RequestParam(defaultValue = "10") int limit) {
        String period = billingPeriod != null ? billingPeriod : getCurrentBillingPeriod();
        List<AnalyticsService.EndpointUsageStats> endpoints = analyticsService.getTopEndpoints(customerId, period, limit);
        return ResponseEntity.ok(ApiResponse.success(endpoints));
    }

    @GetMapping("/revenue-history")
    @Operation(summary = "Get revenue history by period")
    public ResponseEntity<ApiResponse<List<AnalyticsService.RevenueByPeriod>>> getRevenueHistory() {
        List<AnalyticsService.RevenueByPeriod> revenue = analyticsService.getRevenueHistory();
        return ResponseEntity.ok(ApiResponse.success(revenue));
    }

    private String getCurrentBillingPeriod() {
        YearMonth yearMonth = YearMonth.from(Instant.now().atOffset(ZoneOffset.UTC));
        return yearMonth.toString();
    }
}
