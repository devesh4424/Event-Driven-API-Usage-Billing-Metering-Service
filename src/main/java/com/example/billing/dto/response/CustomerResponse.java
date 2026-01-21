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
public class CustomerResponse {

    private UUID id;
    private String email;
    private String name;
    private String companyName;
    private PlanResponse plan;
    private String status;
    private String billingEmail;
    private String taxId;
    private String address;
    private Instant createdAt;
    private Instant updatedAt;
}
