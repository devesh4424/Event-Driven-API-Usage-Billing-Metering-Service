package com.example.billing.repository;

import com.example.billing.domain.entity.Plan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlanRepository extends JpaRepository<Plan, UUID> {

    Optional<Plan> findByName(String name);

    boolean existsByName(String name);

    List<Plan> findByActiveTrue();

    @Query("SELECT p FROM Plan p WHERE p.active = true ORDER BY p.basePrice ASC")
    List<Plan> findAllActiveOrderByPrice();

    Optional<Plan> findByType(Plan.PlanType type);

    @Query("SELECT p FROM Plan p WHERE p.type = 'FREE' AND p.active = true")
    Optional<Plan> findDefaultFreePlan();
}
