package com.example.billing.controller;

import com.example.billing.dto.request.UsageEventRequest;
import com.example.billing.dto.response.ApiResponse;
import com.example.billing.dto.response.QuotaStatusResponse;
import com.example.billing.dto.response.UsageResponse;
import com.example.billing.service.QuotaService;
import com.example.billing.service.UsageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/usage")
@RequiredArgsConstructor
@Tag(name = "Usage", description = "Usage ingestion and tracking APIs")
public class UsageController {

    private final UsageService usageService;
    private final QuotaService quotaService;

    @PostMapping
    @Operation(summary = "Ingest a usage event (async via Kafka)")
    public ResponseEntity<ApiResponse<Void>> ingestUsage(
            @Valid @RequestBody UsageEventRequest request) {
        usageService.ingestUsageAsync(request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success(null, "Usage event accepted for processing"));
    }

    @PostMapping("/sync")
    @Operation(summary = "Ingest a usage event synchronously")
    public ResponseEntity<ApiResponse<Void>> ingestUsageSync(
            @Valid @RequestBody UsageEventRequest request) {
        usageService.processUsageEvent(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(null, "Usage event processed"));
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "Get current month usage for a customer")
    public ResponseEntity<ApiResponse<UsageResponse>> getCurrentUsage(
            @PathVariable UUID customerId) {
        UsageResponse usage = usageService.getCurrentUsage(customerId);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }

    @GetMapping("/customer/{customerId}/period/{billingPeriod}")
    @Operation(summary = "Get usage for a specific billing period")
    public ResponseEntity<ApiResponse<UsageResponse>> getUsage(
            @PathVariable UUID customerId,
            @PathVariable String billingPeriod) {
        UsageResponse usage = usageService.getUsage(customerId, billingPeriod);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }

    @GetMapping("/customer/{customerId}/endpoints")
    @Operation(summary = "Get usage breakdown by endpoint")
    public ResponseEntity<ApiResponse<List<UsageResponse.EndpointUsage>>> getUsageByEndpoint(
            @PathVariable UUID customerId,
            @RequestParam(required = false) String billingPeriod) {
        String period = billingPeriod != null ? billingPeriod : usageService.getBillingPeriod(java.time.Instant.now());
        List<UsageResponse.EndpointUsage> usage = usageService.getUsageByEndpoint(customerId, period);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }

    @GetMapping("/customer/{customerId}/daily")
    @Operation(summary = "Get daily usage breakdown")
    public ResponseEntity<ApiResponse<List<UsageResponse.DailyUsage>>> getDailyUsage(
            @PathVariable UUID customerId,
            @RequestParam(required = false) String billingPeriod) {
        String period = billingPeriod != null ? billingPeriod : usageService.getBillingPeriod(java.time.Instant.now());
        List<UsageResponse.DailyUsage> usage = usageService.getDailyUsage(customerId, period);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }
}
