package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyResponse {

    private UUID id;
    private String keyPrefix;
    private String name;
    private UUID customerId;
    private String status;
    private Instant expiresAt;
    private Instant lastUsedAt;
    private Long usageCount;
    private List<String> scopes;
    private Instant createdAt;
}
