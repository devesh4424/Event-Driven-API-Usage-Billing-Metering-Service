package com.example.billing.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "invoice_line_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceLineItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private Long quantity;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 6)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LineItemType type;

    @Column(name = "sort_order")
    @Builder.Default
    private Integer sortOrder = 0;

    public enum LineItemType {
        BASE_FEE,
        USAGE,
        OVERAGE,
        DISCOUNT,
        TAX,
        CREDIT
    }

    public void calculateAmount() {
        this.amount = unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
