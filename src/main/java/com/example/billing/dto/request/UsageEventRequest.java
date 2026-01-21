package com.example.billing.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UsageEventRequest {

    @NotBlank(message = "API key is required")
    private String apiKey;

    @NotBlank(message = "Endpoint is required")
    private String endpoint;

    @Positive(message = "Units must be positive")
    @Builder.Default
    private Long units = 1L;

    @NotNull(message = "Timestamp is required")
    private Instant timestamp;

    @NotBlank(message = "Event ID is required for idempotency")
    private String eventId;

    private Integer responseTimeMs;

    private Integer statusCode;

    private Long requestSizeBytes;

    private Long responseSizeBytes;

    private String ipAddress;

    private String userAgent;

    private String metadata;
}
