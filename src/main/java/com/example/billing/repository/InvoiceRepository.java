package com.example.billing.repository;

import com.example.billing.domain.entity.Invoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    Optional<Invoice> findByCustomerIdAndBillingPeriod(UUID customerId, String billingPeriod);

    Page<Invoice> findByCustomerId(UUID customerId, Pageable pageable);

    List<Invoice> findByCustomerIdOrderByBillingPeriodDesc(UUID customerId);

    List<Invoice> findByStatus(Invoice.InvoiceStatus status);

    @Query("SELECT i FROM Invoice i WHERE i.status = 'ISSUED' AND i.dueDate < :today")
    List<Invoice> findOverdueInvoices(@Param("today") LocalDate today);

    @Query("SELECT i FROM Invoice i WHERE i.billingPeriod = :billingPeriod")
    List<Invoice> findByBillingPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT i FROM Invoice i JOIN FETCH i.customer WHERE i.billingPeriod = :billingPeriod AND i.status = :status")
    List<Invoice> findByBillingPeriodAndStatus(
            @Param("billingPeriod") String billingPeriod,
            @Param("status") Invoice.InvoiceStatus status);

    @Query("SELECT SUM(i.totalAmount) FROM Invoice i WHERE i.billingPeriod = :billingPeriod AND i.status IN ('ISSUED', 'PAID')")
    BigDecimal getTotalRevenueByPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT SUM(i.totalAmount) FROM Invoice i WHERE i.status = 'PAID' AND i.billingPeriod = :billingPeriod")
    BigDecimal getPaidRevenueByPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT COUNT(i) FROM Invoice i WHERE i.billingPeriod = :billingPeriod")
    Long countByBillingPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("""
        SELECT i.billingPeriod, COUNT(i), SUM(i.totalAmount) 
        FROM Invoice i 
        WHERE i.status IN ('ISSUED', 'PAID') 
        GROUP BY i.billingPeriod 
        ORDER BY i.billingPeriod DESC
        """)
    List<Object[]> getRevenueByPeriod();

    boolean existsByCustomerIdAndBillingPeriod(UUID customerId, String billingPeriod);

    @Query("SELECT MAX(i.invoiceNumber) FROM Invoice i WHERE i.invoiceNumber LIKE :prefix%")
    String findLastInvoiceNumberWithPrefix(@Param("prefix") String prefix);
}
