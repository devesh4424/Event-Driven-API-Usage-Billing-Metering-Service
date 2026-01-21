package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanResponse {

    private UUID id;
    private String name;
    private String description;
    private Long monthlyQuota;
    private BigDecimal basePrice;
    private BigDecimal pricePerUnit;
    private BigDecimal overagePricePerUnit;
    private String type;
    private Boolean active;
    private Integer rateLimitPerSecond;
    private Integer rateLimitPerMinute;
    private Integer maxApiKeys;
}
