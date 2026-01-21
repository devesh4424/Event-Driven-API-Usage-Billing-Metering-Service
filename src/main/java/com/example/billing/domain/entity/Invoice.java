package com.example.billing.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "invoices", indexes = {
        @Index(name = "idx_invoice_customer_period", columnList = "customer_id, billing_period", unique = true),
        @Index(name = "idx_invoice_number", columnList = "invoice_number", unique = true),
        @Index(name = "idx_invoice_status", columnList = "status"),
        @Index(name = "idx_invoice_due_date", columnList = "due_date")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_number", nullable = false, unique = true)
    private String invoiceNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "billing_period", nullable = false, length = 7)
    private String billingPeriod;

    @Column(name = "base_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal baseAmount;

    @Column(name = "usage_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal usageAmount = BigDecimal.ZERO;

    @Column(name = "overage_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal overageAmount = BigDecimal.ZERO;

    @Column(name = "discount_amount", precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "tax_amount", precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "USD";

    @Column(name = "total_units", nullable = false)
    private Long totalUnits;

    @Column(name = "quota_units", nullable = false)
    private Long quotaUnits;

    @Column(name = "overage_units")
    @Builder.Default
    private Long overageUnits = 0L;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private InvoiceStatus status = InvoiceStatus.DRAFT;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "payment_method")
    private String paymentMethod;

    @Column(name = "payment_reference")
    private String paymentReference;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<InvoiceLineItem> lineItems = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public enum InvoiceStatus {
        DRAFT,
        PENDING,
        ISSUED,
        PAID,
        OVERDUE,
        CANCELLED,
        REFUNDED
    }

    public void addLineItem(InvoiceLineItem lineItem) {
        lineItems.add(lineItem);
        lineItem.setInvoice(this);
    }

    public void calculateTotal() {
        BigDecimal subtotal = baseAmount
                .add(usageAmount)
                .add(overageAmount)
                .subtract(discountAmount != null ? discountAmount : BigDecimal.ZERO);
        this.totalAmount = subtotal.add(taxAmount != null ? taxAmount : BigDecimal.ZERO);
    }

    public void markAsPaid(String paymentReference, String paymentMethod) {
        this.status = InvoiceStatus.PAID;
        this.paidAt = Instant.now();
        this.paymentReference = paymentReference;
        this.paymentMethod = paymentMethod;
    }

    public void issue() {
        this.status = InvoiceStatus.ISSUED;
        this.issueDate = LocalDate.now();
    }
}
