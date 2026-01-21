package com.example.billing.service;

import com.example.billing.domain.entity.ApiKey;
import com.example.billing.domain.entity.Customer;
import com.example.billing.dto.request.CreateApiKeyRequest;
import com.example.billing.dto.response.ApiKeyCreatedResponse;
import com.example.billing.dto.response.ApiKeyResponse;
import com.example.billing.exception.ApiKeyLimitExceededException;
import com.example.billing.exception.ApiKeyNotFoundException;
import com.example.billing.exception.CustomerNotFoundException;
import com.example.billing.repository.ApiKeyRepository;
import com.example.billing.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService {

    private static final String API_KEY_PREFIX = "bm_";
    private static final int API_KEY_LENGTH = 32;
    private static final SecureRandom secureRandom = new SecureRandom();

    private final ApiKeyRepository apiKeyRepository;
    private final CustomerRepository customerRepository;

    @Transactional
    public ApiKeyCreatedResponse createApiKey(CreateApiKeyRequest request) {
        log.info("Creating API key for customer: {}", request.getCustomerId());

        Customer customer = customerRepository.findByIdWithPlan(request.getCustomerId())
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + request.getCustomerId()));

        long activeKeyCount = apiKeyRepository.countActiveByCustomerId(customer.getId());
        if (activeKeyCount >= customer.getPlan().getMaxApiKeys()) {
            throw new ApiKeyLimitExceededException(
                    "Maximum API key limit reached. Plan allows " + customer.getPlan().getMaxApiKeys() + " keys.");
        }

        String rawKey = generateApiKey();
        String keyHash = hashApiKey(rawKey);
        String keyPrefix = rawKey.substring(0, Math.min(12, rawKey.length()));

        String scopes = request.getScopes() != null ? String.join(",", request.getScopes()) : null;
        String ipWhitelist = request.getIpWhitelist() != null ? String.join(",", request.getIpWhitelist()) : null;

        ApiKey apiKey = ApiKey.builder()
                .keyHash(keyHash)
                .keyPrefix(keyPrefix)
                .name(request.getName())
                .customer(customer)
                .status(ApiKey.ApiKeyStatus.ACTIVE)
                .expiresAt(request.getExpiresAt())
                .scopes(scopes)
                .ipWhitelist(ipWhitelist)
                .usageCount(0L)
                .build();

        apiKey = apiKeyRepository.save(apiKey);
        log.info("API key created with ID: {}", apiKey.getId());

        return ApiKeyCreatedResponse.builder()
                .id(apiKey.getId())
                .apiKey(rawKey)
                .keyPrefix(keyPrefix)
                .name(apiKey.getName())
                .customerId(customer.getId())
                .status(apiKey.getStatus().name())
                .expiresAt(apiKey.getExpiresAt())
                .createdAt(apiKey.getCreatedAt())
                .message("Store this API key securely. It will not be shown again.")
                .build();
    }

    @Transactional(readOnly = true)
    public ApiKeyResponse getApiKey(UUID id) {
        ApiKey apiKey = apiKeyRepository.findById(id)
                .orElseThrow(() -> new ApiKeyNotFoundException("API key not found: " + id));
        return mapToResponse(apiKey);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> getApiKeysByCustomer(UUID customerId) {
        return apiKeyRepository.findByCustomerId(customerId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ApiKey validateApiKey(String rawKey) {
        String keyHash = hashApiKey(rawKey);
        ApiKey apiKey = apiKeyRepository.findByKeyHashWithCustomerAndPlan(keyHash)
                .orElseThrow(() -> new ApiKeyNotFoundException("Invalid API key"));

        if (!apiKey.isValid()) {
            throw new ApiKeyNotFoundException("API key is not valid (expired or disabled)");
        }

        return apiKey;
    }

    @Transactional
    public void updateLastUsed(UUID apiKeyId) {
        apiKeyRepository.updateLastUsed(apiKeyId, Instant.now());
    }

    @Transactional
    public ApiKeyResponse disableApiKey(UUID id) {
        log.info("Disabling API key: {}", id);
        ApiKey apiKey = apiKeyRepository.findById(id)
                .orElseThrow(() -> new ApiKeyNotFoundException("API key not found: " + id));
        apiKey.setStatus(ApiKey.ApiKeyStatus.DISABLED);
        apiKey = apiKeyRepository.save(apiKey);
        return mapToResponse(apiKey);
    }

    @Transactional
    public ApiKeyResponse enableApiKey(UUID id) {
        log.info("Enabling API key: {}", id);
        ApiKey apiKey = apiKeyRepository.findById(id)
                .orElseThrow(() -> new ApiKeyNotFoundException("API key not found: " + id));
        apiKey.setStatus(ApiKey.ApiKeyStatus.ACTIVE);
        apiKey = apiKeyRepository.save(apiKey);
        return mapToResponse(apiKey);
    }

    @Transactional
    public ApiKeyCreatedResponse rotateApiKey(UUID id) {
        log.info("Rotating API key: {}", id);
        
        ApiKey oldKey = apiKeyRepository.findById(id)
                .orElseThrow(() -> new ApiKeyNotFoundException("API key not found: " + id));

        String rawKey = generateApiKey();
        String keyHash = hashApiKey(rawKey);
        String keyPrefix = rawKey.substring(0, Math.min(12, rawKey.length()));

        ApiKey newKey = ApiKey.builder()
                .keyHash(keyHash)
                .keyPrefix(keyPrefix)
                .name(oldKey.getName() + " (rotated)")
                .customer(oldKey.getCustomer())
                .status(ApiKey.ApiKeyStatus.ACTIVE)
                .expiresAt(oldKey.getExpiresAt())
                .scopes(oldKey.getScopes())
                .ipWhitelist(oldKey.getIpWhitelist())
                .rotatedFromId(oldKey.getId())
                .usageCount(0L)
                .build();

        oldKey.setStatus(ApiKey.ApiKeyStatus.REVOKED);
        apiKeyRepository.save(oldKey);
        newKey = apiKeyRepository.save(newKey);

        log.info("API key rotated. New key ID: {}", newKey.getId());

        return ApiKeyCreatedResponse.builder()
                .id(newKey.getId())
                .apiKey(rawKey)
                .keyPrefix(keyPrefix)
                .name(newKey.getName())
                .customerId(newKey.getCustomer().getId())
                .status(newKey.getStatus().name())
                .expiresAt(newKey.getExpiresAt())
                .createdAt(newKey.getCreatedAt())
                .message("Store this API key securely. The old key has been revoked.")
                .build();
    }

    @Transactional
    public void revokeApiKey(UUID id) {
        log.info("Revoking API key: {}", id);
        ApiKey apiKey = apiKeyRepository.findById(id)
                .orElseThrow(() -> new ApiKeyNotFoundException("API key not found: " + id));
        apiKey.setStatus(ApiKey.ApiKeyStatus.REVOKED);
        apiKeyRepository.save(apiKey);
    }

    private String generateApiKey() {
        byte[] randomBytes = new byte[API_KEY_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        return API_KEY_PREFIX + encoded;
    }

    private String hashApiKey(String rawKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    private ApiKeyResponse mapToResponse(ApiKey apiKey) {
        List<String> scopes = apiKey.getScopes() != null 
                ? Arrays.asList(apiKey.getScopes().split(",")) : null;

        return ApiKeyResponse.builder()
                .id(apiKey.getId())
                .keyPrefix(apiKey.getKeyPrefix())
                .name(apiKey.getName())
                .customerId(apiKey.getCustomer().getId())
                .status(apiKey.getStatus().name())
                .expiresAt(apiKey.getExpiresAt())
                .lastUsedAt(apiKey.getLastUsedAt())
                .usageCount(apiKey.getUsageCount())
                .scopes(scopes)
                .createdAt(apiKey.getCreatedAt())
                .build();
    }
}
