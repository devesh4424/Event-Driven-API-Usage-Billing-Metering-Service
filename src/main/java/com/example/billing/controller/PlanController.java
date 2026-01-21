package com.example.billing.controller;

import com.example.billing.dto.request.CreatePlanRequest;
import com.example.billing.dto.response.ApiResponse;
import com.example.billing.dto.response.PlanResponse;
import com.example.billing.service.PlanService;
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
@RequestMapping("/plans")
@RequiredArgsConstructor
@Tag(name = "Plans", description = "Pricing plan management APIs")
public class PlanController {

    private final PlanService planService;

    @PostMapping
    @Operation(summary = "Create a new pricing plan")
    public ResponseEntity<ApiResponse<PlanResponse>> createPlan(
            @Valid @RequestBody CreatePlanRequest request) {
        PlanResponse plan = planService.createPlan(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(plan, "Plan created successfully"));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get plan by ID")
    public ResponseEntity<ApiResponse<PlanResponse>> getPlan(@PathVariable UUID id) {
        PlanResponse plan = planService.getPlan(id);
        return ResponseEntity.ok(ApiResponse.success(plan));
    }

    @GetMapping("/name/{name}")
    @Operation(summary = "Get plan by name")
    public ResponseEntity<ApiResponse<PlanResponse>> getPlanByName(@PathVariable String name) {
        PlanResponse plan = planService.getPlanByName(name);
        return ResponseEntity.ok(ApiResponse.success(plan));
    }

    @GetMapping
    @Operation(summary = "Get all active plans")
    public ResponseEntity<ApiResponse<List<PlanResponse>>> getAllPlans() {
        List<PlanResponse> plans = planService.getAllPlans();
        return ResponseEntity.ok(ApiResponse.success(plans));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update plan")
    public ResponseEntity<ApiResponse<PlanResponse>> updatePlan(
            @PathVariable UUID id,
            @Valid @RequestBody CreatePlanRequest request) {
        PlanResponse plan = planService.updatePlan(id, request);
        return ResponseEntity.ok(ApiResponse.success(plan, "Plan updated successfully"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Deactivate plan")
    public ResponseEntity<ApiResponse<Void>> deactivatePlan(@PathVariable UUID id) {
        planService.deactivatePlan(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Plan deactivated successfully"));
    }
}
