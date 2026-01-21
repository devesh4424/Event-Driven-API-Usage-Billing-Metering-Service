package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyCreatedResponse {

    private UUID id;
    private String apiKey;  // Only returned on creation - full key
    private String keyPrefix;
    private String name;
    private UUID customerId;
    private String status;
    private Instant expiresAt;
    private Instant createdAt;
    private String message;
}
