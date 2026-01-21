package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuotaStatusResponse {

    private UUID customerId;
    private String billingPeriod;
    private Long usedUnits;
    private Long quotaLimit;
    private Long remainingUnits;
    private Double usagePercentage;
    private Boolean softLimitReached;
    private Boolean hardLimitReached;
    private String status;
    private String planName;
}
