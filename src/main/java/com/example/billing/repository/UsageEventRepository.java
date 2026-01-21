package com.example.billing.repository;

import com.example.billing.domain.entity.UsageEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UsageEventRepository extends JpaRepository<UsageEvent, UUID> {

    Optional<UsageEvent> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    Page<UsageEvent> findByCustomerId(UUID customerId, Pageable pageable);

    @Query("SELECT u FROM UsageEvent u WHERE u.customer.id = :customerId AND u.timestamp BETWEEN :start AND :end")
    List<UsageEvent> findByCustomerIdAndTimestampBetween(
            @Param("customerId") UUID customerId,
            @Param("start") Instant start,
            @Param("end") Instant end);

    @Query("SELECT u FROM UsageEvent u WHERE u.processed = false ORDER BY u.timestamp ASC")
    Page<UsageEvent> findUnprocessedEvents(Pageable pageable);

    @Query("SELECT u FROM UsageEvent u WHERE u.billingPeriod = :billingPeriod AND u.customer.id = :customerId")
    List<UsageEvent> findByBillingPeriodAndCustomerId(
            @Param("billingPeriod") String billingPeriod,
            @Param("customerId") UUID customerId);

    @Modifying
    @Query("UPDATE UsageEvent u SET u.processed = true WHERE u.id IN :ids")
    int markAsProcessed(@Param("ids") List<UUID> ids);

    @Query("SELECT SUM(u.units) FROM UsageEvent u WHERE u.customer.id = :customerId AND u.billingPeriod = :billingPeriod")
    Long sumUnitsByCustomerAndPeriod(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query("""
        SELECT u.endpoint, COUNT(u), SUM(u.units) 
        FROM UsageEvent u 
        WHERE u.customer.id = :customerId AND u.billingPeriod = :billingPeriod 
        GROUP BY u.endpoint 
        ORDER BY SUM(u.units) DESC
        """)
    List<Object[]> getUsageByEndpoint(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query(value = """
        SELECT DATE(timestamp) as date, COUNT(*) as requests, SUM(units) as units
        FROM usage_events
        WHERE customer_id = :customerId AND billing_period = :billingPeriod
        GROUP BY DATE(timestamp)
        ORDER BY date
        """, nativeQuery = true)
    List<Object[]> getDailyUsage(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query(value = """
        SELECT EXTRACT(HOUR FROM timestamp) as hour, COUNT(*) as requests
        FROM usage_events
        WHERE customer_id = :customerId AND billing_period = :billingPeriod
        GROUP BY EXTRACT(HOUR FROM timestamp)
        ORDER BY requests DESC
        LIMIT 1
        """, nativeQuery = true)
    Object[] getPeakUsageHour(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query("SELECT AVG(u.responseTimeMs) FROM UsageEvent u WHERE u.customer.id = :customerId AND u.billingPeriod = :billingPeriod")
    Double getAverageResponseTime(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query("SELECT COUNT(u) FROM UsageEvent u WHERE u.customer.id = :customerId AND u.billingPeriod = :billingPeriod AND u.statusCode >= 200 AND u.statusCode < 300")
    Long countSuccessfulRequests(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);

    @Query("SELECT COUNT(u) FROM UsageEvent u WHERE u.customer.id = :customerId AND u.billingPeriod = :billingPeriod AND (u.statusCode < 200 OR u.statusCode >= 300)")
    Long countFailedRequests(@Param("customerId") UUID customerId, @Param("billingPeriod") String billingPeriod);
}
