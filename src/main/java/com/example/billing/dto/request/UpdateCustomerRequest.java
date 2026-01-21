package com.example.billing.dto.request;

import jakarta.validation.constraints.Email;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCustomerRequest {

    private String name;

    private String companyName;

    private UUID planId;

    @Email(message = "Invalid email format")
    private String billingEmail;

    private String taxId;

    private String address;

    private String status;
}
