package com.example.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceResponse {

    private UUID id;
    private String invoiceNumber;
    private UUID customerId;
    private String customerName;
    private String customerEmail;
    private String billingPeriod;
    private BigDecimal baseAmount;
    private BigDecimal usageAmount;
    private BigDecimal overageAmount;
    private BigDecimal discountAmount;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private String currency;
    private Long totalUnits;
    private Long quotaUnits;
    private Long overageUnits;
    private String status;
    private LocalDate issueDate;
    private LocalDate dueDate;
    private Instant paidAt;
    private List<LineItemResponse> lineItems;
    private Instant createdAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineItemResponse {
        private String description;
        private Long quantity;
        private BigDecimal unitPrice;
        private BigDecimal amount;
        private String type;
    }
}
