package com.example.billing.controller;

import com.example.billing.dto.response.ApiResponse;
import com.example.billing.dto.response.InvoiceResponse;
import com.example.billing.dto.response.UsageResponse;
import com.example.billing.service.BillingService;
import com.example.billing.service.UsageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/billing")
@RequiredArgsConstructor
@Tag(name = "Billing", description = "Billing and invoice management APIs")
public class BillingController {

    private final BillingService billingService;
    private final UsageService usageService;

    @GetMapping("/usage")
    @Operation(summary = "Get usage summary for billing")
    public ResponseEntity<ApiResponse<UsageResponse>> getUsageForBilling(
            @RequestParam UUID customerId,
            @RequestParam(required = false) String month) {
        String period = month != null ? month : usageService.getBillingPeriod(Instant.now());
        UsageResponse usage = usageService.getUsage(customerId, period);
        return ResponseEntity.ok(ApiResponse.success(usage));
    }

    @PostMapping("/invoice/generate")
    @Operation(summary = "Generate invoice for a customer")
    public ResponseEntity<ApiResponse<InvoiceResponse>> generateInvoice(
            @RequestParam UUID customerId,
            @RequestParam String billingPeriod) {
        InvoiceResponse invoice = billingService.generateInvoice(customerId, billingPeriod);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(invoice, "Invoice generated successfully"));
    }

    @GetMapping("/invoice/{id}")
    @Operation(summary = "Get invoice by ID")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoice(@PathVariable UUID id) {
        InvoiceResponse invoice = billingService.getInvoice(id);
        return ResponseEntity.ok(ApiResponse.success(invoice));
    }

    @GetMapping("/invoice/number/{invoiceNumber}")
    @Operation(summary = "Get invoice by invoice number")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoiceByNumber(
            @PathVariable String invoiceNumber) {
        InvoiceResponse invoice = billingService.getInvoiceByNumber(invoiceNumber);
        return ResponseEntity.ok(ApiResponse.success(invoice));
    }

    @GetMapping("/invoice/customer/{customerId}")
    @Operation(summary = "Get all invoices for a customer")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> getInvoicesByCustomer(
            @PathVariable UUID customerId,
            Pageable pageable) {
        Page<InvoiceResponse> invoices = billingService.getInvoicesByCustomer(customerId, pageable);
        return ResponseEntity.ok(ApiResponse.success(invoices));
    }

    @GetMapping("/invoices/period/{billingPeriod}")
    @Operation(summary = "Get all invoices for a billing period")
    public ResponseEntity<ApiResponse<List<InvoiceResponse>>> getInvoicesByPeriod(
            @PathVariable String billingPeriod) {
        List<InvoiceResponse> invoices = billingService.getInvoicesByPeriod(billingPeriod);
        return ResponseEntity.ok(ApiResponse.success(invoices));
    }

    @PostMapping("/invoice/{id}/issue")
    @Operation(summary = "Issue an invoice")
    public ResponseEntity<ApiResponse<InvoiceResponse>> issueInvoice(@PathVariable UUID id) {
        InvoiceResponse invoice = billingService.issueInvoice(id);
        return ResponseEntity.ok(ApiResponse.success(invoice, "Invoice issued successfully"));
    }

    @PostMapping("/invoice/{id}/pay")
    @Operation(summary = "Mark invoice as paid")
    public ResponseEntity<ApiResponse<InvoiceResponse>> markAsPaid(
            @PathVariable UUID id,
            @RequestParam String paymentReference,
            @RequestParam(defaultValue = "card") String paymentMethod) {
        InvoiceResponse invoice = billingService.markAsPaid(id, paymentReference, paymentMethod);
        return ResponseEntity.ok(ApiResponse.success(invoice, "Invoice marked as paid"));
    }

    @PostMapping("/close-month")
    @Operation(summary = "Close billing month and generate all invoices")
    public ResponseEntity<ApiResponse<Void>> closeMonth(@RequestParam String billingPeriod) {
        billingService.closeMonth(billingPeriod);
        return ResponseEntity.ok(ApiResponse.success(null, "Billing month closed: " + billingPeriod));
    }

    @GetMapping("/revenue/{billingPeriod}")
    @Operation(summary = "Get total revenue for a billing period")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRevenue(
            @PathVariable String billingPeriod) {
        BigDecimal revenue = billingService.getTotalRevenueByPeriod(billingPeriod);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "billingPeriod", billingPeriod,
                "totalRevenue", revenue
        )));
    }
}
