package com.example.billing.controller;

import com.example.billing.dto.request.CreateApiKeyRequest;
import com.example.billing.dto.response.ApiKeyCreatedResponse;
import com.example.billing.dto.response.ApiKeyResponse;
import com.example.billing.dto.response.ApiResponse;
import com.example.billing.service.ApiKeyService;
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
@RequestMapping("/api-keys")
@RequiredArgsConstructor
@Tag(name = "API Keys", description = "API key management")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    @PostMapping
    @Operation(summary = "Create a new API key")
    public ResponseEntity<ApiResponse<ApiKeyCreatedResponse>> createApiKey(
            @Valid @RequestBody CreateApiKeyRequest request) {
        ApiKeyCreatedResponse apiKey = apiKeyService.createApiKey(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(apiKey, "API key created successfully. Store it securely!"));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get API key details by ID")
    public ResponseEntity<ApiResponse<ApiKeyResponse>> getApiKey(@PathVariable UUID id) {
        ApiKeyResponse apiKey = apiKeyService.getApiKey(id);
        return ResponseEntity.ok(ApiResponse.success(apiKey));
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "Get all API keys for a customer")
    public ResponseEntity<ApiResponse<List<ApiKeyResponse>>> getApiKeysByCustomer(
            @PathVariable UUID customerId) {
        List<ApiKeyResponse> apiKeys = apiKeyService.getApiKeysByCustomer(customerId);
        return ResponseEntity.ok(ApiResponse.success(apiKeys));
    }

    @PostMapping("/{id}/disable")
    @Operation(summary = "Disable an API key")
    public ResponseEntity<ApiResponse<ApiKeyResponse>> disableApiKey(@PathVariable UUID id) {
        ApiKeyResponse apiKey = apiKeyService.disableApiKey(id);
        return ResponseEntity.ok(ApiResponse.success(apiKey, "API key disabled"));
    }

    @PostMapping("/{id}/enable")
    @Operation(summary = "Enable a disabled API key")
    public ResponseEntity<ApiResponse<ApiKeyResponse>> enableApiKey(@PathVariable UUID id) {
        ApiKeyResponse apiKey = apiKeyService.enableApiKey(id);
        return ResponseEntity.ok(ApiResponse.success(apiKey, "API key enabled"));
    }

    @PostMapping("/{id}/rotate")
    @Operation(summary = "Rotate an API key (creates new key, revokes old)")
    public ResponseEntity<ApiResponse<ApiKeyCreatedResponse>> rotateApiKey(@PathVariable UUID id) {
        ApiKeyCreatedResponse apiKey = apiKeyService.rotateApiKey(id);
        return ResponseEntity.ok(ApiResponse.success(apiKey, "API key rotated successfully"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Revoke an API key")
    public ResponseEntity<ApiResponse<Void>> revokeApiKey(@PathVariable UUID id) {
        apiKeyService.revokeApiKey(id);
        return ResponseEntity.ok(ApiResponse.success(null, "API key revoked"));
    }
}
