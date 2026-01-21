package com.example.billing.controller;

import com.example.billing.dto.response.ApiResponse;
import com.example.billing.dto.response.QuotaStatusResponse;
import com.example.billing.service.QuotaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/quota")
@RequiredArgsConstructor
@Tag(name = "Quota", description = "Quota management and status APIs")
public class QuotaController {

    private final QuotaService quotaService;

    @GetMapping("/status/{customerId}")
    @Operation(summary = "Get quota status for a customer")
    public ResponseEntity<ApiResponse<QuotaStatusResponse>> getQuotaStatus(
            @PathVariable UUID customerId) {
        QuotaStatusResponse status = quotaService.getQuotaStatus(customerId);
        return ResponseEntity.ok(ApiResponse.success(status));
    }

    @GetMapping("/current/{customerId}")
    @Operation(summary = "Get current usage count from Redis")
    public ResponseEntity<ApiResponse<Long>> getCurrentUsage(@PathVariable UUID customerId) {
        long usage = quotaService.getCurrentUsage(customerId);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }

    @PostMapping("/reset/{customerId}")
    @Operation(summary = "Reset quota for a customer (admin only)")
    public ResponseEntity<ApiResponse<Void>> resetQuota(@PathVariable UUID customerId) {
        quotaService.resetQuota(customerId);
        return ResponseEntity.ok(ApiResponse.success(null, "Quota reset successfully"));
    }
}
