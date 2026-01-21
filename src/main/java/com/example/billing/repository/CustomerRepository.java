package com.example.billing.repository;

import com.example.billing.domain.entity.Customer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByEmail(String email);

    boolean existsByEmail(String email);

    Page<Customer> findByStatus(Customer.CustomerStatus status, Pageable pageable);

    @Query("SELECT c FROM Customer c WHERE c.plan.id = :planId")
    List<Customer> findByPlanId(@Param("planId") UUID planId);

    @Query("SELECT c FROM Customer c WHERE c.status = 'ACTIVE'")
    List<Customer> findAllActive();

    @Query("SELECT c FROM Customer c JOIN FETCH c.plan WHERE c.id = :id")
    Optional<Customer> findByIdWithPlan(@Param("id") UUID id);

    @Query("SELECT c FROM Customer c JOIN FETCH c.apiKeys WHERE c.id = :id")
    Optional<Customer> findByIdWithApiKeys(@Param("id") UUID id);

    @Query("""
        SELECT c FROM Customer c 
        JOIN FETCH c.plan 
        WHERE c.status = 'ACTIVE'
        """)
    List<Customer> findAllActiveWithPlans();

    @Query(value = """
        SELECT c.* FROM customers c
        JOIN monthly_usage mu ON c.id = mu.customer_id
        WHERE mu.billing_period = :billingPeriod
        ORDER BY mu.total_units DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Customer> findTopCustomersByUsage(@Param("billingPeriod") String billingPeriod, @Param("limit") int limit);
}
