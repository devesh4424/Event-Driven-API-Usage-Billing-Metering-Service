package com.example.billing.service;

import com.example.billing.domain.entity.*;
import com.example.billing.dto.response.InvoiceResponse;
import com.example.billing.exception.BillingException;
import com.example.billing.exception.CustomerNotFoundException;
import com.example.billing.exception.InvoiceNotFoundException;
import com.example.billing.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BillingService {

    private final InvoiceRepository invoiceRepository;
    private final MonthlyUsageRepository monthlyUsageRepository;
    private final CustomerRepository customerRepository;
    private final ObjectMapper objectMapper;

    @Value("${app.billing.invoice-due-days:30}")
    private int invoiceDueDays;

    @Value("${app.billing.currency:USD}")
    private String defaultCurrency;

    @Transactional
    public InvoiceResponse generateInvoice(UUID customerId, String billingPeriod) {
        log.info("Generating invoice for customer: {} period: {}", customerId, billingPeriod);

        Customer customer = customerRepository.findByIdWithPlan(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + customerId));

        if (invoiceRepository.existsByCustomerIdAndBillingPeriod(customerId, billingPeriod)) {
            throw new BillingException("Invoice already exists for customer: " + customerId + " period: " + billingPeriod);
        }

        MonthlyUsage monthlyUsage = monthlyUsageRepository
                .findByCustomerIdAndBillingPeriod(customerId, billingPeriod)
                .orElse(createEmptyMonthlyUsage(customer, billingPeriod));

        Plan plan = customer.getPlan();

        // Calculate amounts
        BigDecimal baseAmount = plan.getBasePrice();
        BigDecimal usageAmount = BigDecimal.ZERO;
        BigDecimal overageAmount = BigDecimal.ZERO;

        long totalUnits = monthlyUsage.getTotalUnits();
        long quotaUnits = monthlyUsage.getQuotaLimit();
        long overageUnits = 0;

        if (totalUnits > quotaUnits) {
            overageUnits = totalUnits - quotaUnits;
            overageAmount = plan.getEffectiveOveragePrice()
                    .multiply(BigDecimal.valueOf(overageUnits))
                    .setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal totalAmount = baseAmount.add(usageAmount).add(overageAmount);

        String invoiceNumber = generateInvoiceNumber(billingPeriod);

        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .customer(customer)
                .billingPeriod(billingPeriod)
                .baseAmount(baseAmount)
                .usageAmount(usageAmount)
                .overageAmount(overageAmount)
                .discountAmount(BigDecimal.ZERO)
                .taxAmount(BigDecimal.ZERO)
                .totalAmount(totalAmount)
                .currency(defaultCurrency)
                .totalUnits(totalUnits)
                .quotaUnits(quotaUnits)
                .overageUnits(overageUnits)
                .status(Invoice.InvoiceStatus.DRAFT)
                .dueDate(LocalDate.now().plusDays(invoiceDueDays))
                .build();

        // Add line items
        addLineItem(invoice, "Monthly subscription - " + plan.getName(), 1L, baseAmount, InvoiceLineItem.LineItemType.BASE_FEE, 1);

        if (totalUnits > 0 && totalUnits <= quotaUnits) {
            addLineItem(invoice, "API usage (within quota)", totalUnits, BigDecimal.ZERO, InvoiceLineItem.LineItemType.USAGE, 2);
        }

        if (overageUnits > 0) {
            addLineItem(invoice, "Overage usage (" + overageUnits + " units @ " + plan.getEffectiveOveragePrice() + ")", 
                    overageUnits, plan.getEffectiveOveragePrice(), InvoiceLineItem.LineItemType.OVERAGE, 3);
        }

        invoice = invoiceRepository.save(invoice);
        log.info("Invoice generated: {} for customer: {}", invoice.getInvoiceNumber(), customerId);

        return mapToResponse(invoice);
    }

    @Transactional
    public void closeMonth(String billingPeriod) {
        log.info("Closing billing month: {}", billingPeriod);

        // Finalize all monthly usage records
        List<MonthlyUsage> usageRecords = monthlyUsageRepository.findUnfinalizedByBillingPeriod(billingPeriod);
        for (MonthlyUsage usage : usageRecords) {
            usage.finalize();
            monthlyUsageRepository.save(usage);
        }

        // Generate invoices for all active customers
        List<Customer> activeCustomers = customerRepository.findAllActiveWithPlans();
        for (Customer customer : activeCustomers) {
            try {
                if (!invoiceRepository.existsByCustomerIdAndBillingPeriod(customer.getId(), billingPeriod)) {
                    generateInvoice(customer.getId(), billingPeriod);
                }
            } catch (Exception e) {
                log.error("Failed to generate invoice for customer: {}", customer.getId(), e);
            }
        }

        log.info("Billing month closed: {}", billingPeriod);
    }

    @Transactional
    public InvoiceResponse issueInvoice(UUID invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found: " + invoiceId));

        invoice.issue();
        invoice = invoiceRepository.save(invoice);

        log.info("Invoice issued: {}", invoice.getInvoiceNumber());
        return mapToResponse(invoice);
    }

    @Transactional
    public InvoiceResponse markAsPaid(UUID invoiceId, String paymentReference, String paymentMethod) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found: " + invoiceId));

        invoice.markAsPaid(paymentReference, paymentMethod);
        invoice = invoiceRepository.save(invoice);

        log.info("Invoice marked as paid: {}", invoice.getInvoiceNumber());
        return mapToResponse(invoice);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getInvoice(UUID invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found: " + invoiceId));
        return mapToResponse(invoice);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getInvoiceByNumber(String invoiceNumber) {
        Invoice invoice = invoiceRepository.findByInvoiceNumber(invoiceNumber)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found: " + invoiceNumber));
        return mapToResponse(invoice);
    }

    @Transactional(readOnly = true)
    public Page<InvoiceResponse> getInvoicesByCustomer(UUID customerId, Pageable pageable) {
        return invoiceRepository.findByCustomerId(customerId, pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> getInvoicesByPeriod(String billingPeriod) {
        return invoiceRepository.findByBillingPeriod(billingPeriod).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public BigDecimal getTotalRevenueByPeriod(String billingPeriod) {
        BigDecimal revenue = invoiceRepository.getTotalRevenueByPeriod(billingPeriod);
        return revenue != null ? revenue : BigDecimal.ZERO;
    }

    private String generateInvoiceNumber(String billingPeriod) {
        String prefix = "INV-" + billingPeriod.replace("-", "") + "-";
        String lastNumber = invoiceRepository.findLastInvoiceNumberWithPrefix(prefix);
        
        int nextSequence = 1;
        if (lastNumber != null) {
            String sequenceStr = lastNumber.substring(prefix.length());
            nextSequence = Integer.parseInt(sequenceStr) + 1;
        }
        
        return prefix + String.format("%04d", nextSequence);
    }

    private void addLineItem(Invoice invoice, String description, Long quantity, BigDecimal unitPrice, 
                            InvoiceLineItem.LineItemType type, int sortOrder) {
        InvoiceLineItem lineItem = InvoiceLineItem.builder()
                .description(description)
                .quantity(quantity)
                .unitPrice(unitPrice)
                .amount(unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP))
                .type(type)
                .sortOrder(sortOrder)
                .build();
        invoice.addLineItem(lineItem);
    }

    private MonthlyUsage createEmptyMonthlyUsage(Customer customer, String billingPeriod) {
        return MonthlyUsage.builder()
                .customer(customer)
                .billingPeriod(billingPeriod)
                .totalUnits(0L)
                .quotaLimit(customer.getPlan().getMonthlyQuota())
                .overageUnits(0L)
                .totalRequests(0L)
                .build();
    }

    private InvoiceResponse mapToResponse(Invoice invoice) {
        Customer customer = invoice.getCustomer();
        
        List<InvoiceResponse.LineItemResponse> lineItems = invoice.getLineItems().stream()
                .map(item -> InvoiceResponse.LineItemResponse.builder()
                        .description(item.getDescription())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .amount(item.getAmount())
                        .type(item.getType().name())
                        .build())
                .collect(Collectors.toList());

        return InvoiceResponse.builder()
                .id(invoice.getId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .customerId(customer.getId())
                .customerName(customer.getName())
                .customerEmail(customer.getEmail())
                .billingPeriod(invoice.getBillingPeriod())
                .baseAmount(invoice.getBaseAmount())
                .usageAmount(invoice.getUsageAmount())
                .overageAmount(invoice.getOverageAmount())
                .discountAmount(invoice.getDiscountAmount())
                .taxAmount(invoice.getTaxAmount())
                .totalAmount(invoice.getTotalAmount())
                .currency(invoice.getCurrency())
                .totalUnits(invoice.getTotalUnits())
                .quotaUnits(invoice.getQuotaUnits())
                .overageUnits(invoice.getOverageUnits())
                .status(invoice.getStatus().name())
                .issueDate(invoice.getIssueDate())
                .dueDate(invoice.getDueDate())
                .paidAt(invoice.getPaidAt())
                .lineItems(lineItems)
                .createdAt(invoice.getCreatedAt())
                .build();
    }
}
