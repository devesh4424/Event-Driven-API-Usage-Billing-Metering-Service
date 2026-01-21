package com.example.billing.repository;

import com.example.billing.domain.entity.MonthlyUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MonthlyUsageRepository extends JpaRepository<MonthlyUsage, UUID> {

    Optional<MonthlyUsage> findByCustomerIdAndBillingPeriod(UUID customerId, String billingPeriod);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MonthlyUsage m WHERE m.customer.id = :customerId AND m.billingPeriod = :billingPeriod")
    Optional<MonthlyUsage> findByCustomerIdAndBillingPeriodForUpdate(
            @Param("customerId") UUID customerId,
            @Param("billingPeriod") String billingPeriod);

    List<MonthlyUsage> findByBillingPeriod(String billingPeriod);

    @Query("SELECT m FROM MonthlyUsage m WHERE m.billingPeriod = :billingPeriod AND m.finalized = false")
    List<MonthlyUsage> findUnfinalizedByBillingPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT m FROM MonthlyUsage m WHERE m.customer.id = :customerId ORDER BY m.billingPeriod DESC")
    List<MonthlyUsage> findByCustomerIdOrderByPeriodDesc(@Param("customerId") UUID customerId);

    @Query("""
        SELECT m FROM MonthlyUsage m 
        JOIN FETCH m.customer c 
        WHERE m.billingPeriod = :billingPeriod 
        ORDER BY m.totalUnits DESC
        """)
    List<MonthlyUsage> findTopUsageByPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT m FROM MonthlyUsage m WHERE m.totalUnits > m.quotaLimit AND m.billingPeriod = :billingPeriod")
    List<MonthlyUsage> findOverQuotaByPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT SUM(m.totalUnits) FROM MonthlyUsage m WHERE m.billingPeriod = :billingPeriod")
    Long getTotalUnitsByPeriod(@Param("billingPeriod") String billingPeriod);

    @Query("SELECT COUNT(m) FROM MonthlyUsage m WHERE m.billingPeriod = :billingPeriod AND m.totalUnits > 0")
    Long countActiveCustomersByPeriod(@Param("billingPeriod") String billingPeriod);
}
