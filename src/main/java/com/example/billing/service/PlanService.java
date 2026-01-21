package com.example.billing.service;

import com.example.billing.domain.entity.Plan;
import com.example.billing.dto.request.CreatePlanRequest;
import com.example.billing.dto.response.PlanResponse;
import com.example.billing.exception.DuplicatePlanException;
import com.example.billing.exception.PlanNotFoundException;
import com.example.billing.repository.PlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlanService {

    private final PlanRepository planRepository;

    @Transactional
    public PlanResponse createPlan(CreatePlanRequest request) {
        log.info("Creating plan: {}", request.getName());

        if (planRepository.existsByName(request.getName())) {
            throw new DuplicatePlanException("Plan with name already exists: " + request.getName());
        }

        Plan.PlanType planType = Plan.PlanType.STANDARD;
        if (request.getType() != null) {
            planType = Plan.PlanType.valueOf(request.getType().toUpperCase());
        }

        Plan plan = Plan.builder()
                .name(request.getName())
                .description(request.getDescription())
                .monthlyQuota(request.getMonthlyQuota())
                .basePrice(request.getBasePrice())
                .pricePerUnit(request.getPricePerUnit())
                .overagePricePerUnit(request.getOveragePricePerUnit() != null 
                        ? request.getOveragePricePerUnit() : request.getPricePerUnit())
                .type(planType)
                .rateLimitPerSecond(request.getRateLimitPerSecond())
                .rateLimitPerMinute(request.getRateLimitPerMinute())
                .maxApiKeys(request.getMaxApiKeys() != null ? request.getMaxApiKeys() : 5)
                .active(true)
                .build();

        plan = planRepository.save(plan);
        log.info("Plan created with ID: {}", plan.getId());

        return mapToResponse(plan);
    }

    @Transactional(readOnly = true)
    public PlanResponse getPlan(UUID id) {
        Plan plan = planRepository.findById(id)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + id));
        return mapToResponse(plan);
    }

    @Transactional(readOnly = true)
    public PlanResponse getPlanByName(String name) {
        Plan plan = planRepository.findByName(name)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + name));
        return mapToResponse(plan);
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> getAllPlans() {
        return planRepository.findAllActiveOrderByPrice().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public PlanResponse updatePlan(UUID id, CreatePlanRequest request) {
        log.info("Updating plan: {}", id);

        Plan plan = planRepository.findById(id)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + id));

        if (request.getName() != null && !request.getName().equals(plan.getName())) {
            if (planRepository.existsByName(request.getName())) {
                throw new DuplicatePlanException("Plan with name already exists: " + request.getName());
            }
            plan.setName(request.getName());
        }

        if (request.getDescription() != null) {
            plan.setDescription(request.getDescription());
        }
        if (request.getMonthlyQuota() != null) {
            plan.setMonthlyQuota(request.getMonthlyQuota());
        }
        if (request.getBasePrice() != null) {
            plan.setBasePrice(request.getBasePrice());
        }
        if (request.getPricePerUnit() != null) {
            plan.setPricePerUnit(request.getPricePerUnit());
        }
        if (request.getOveragePricePerUnit() != null) {
            plan.setOveragePricePerUnit(request.getOveragePricePerUnit());
        }
        if (request.getType() != null) {
            plan.setType(Plan.PlanType.valueOf(request.getType().toUpperCase()));
        }
        if (request.getRateLimitPerSecond() != null) {
            plan.setRateLimitPerSecond(request.getRateLimitPerSecond());
        }
        if (request.getRateLimitPerMinute() != null) {
            plan.setRateLimitPerMinute(request.getRateLimitPerMinute());
        }
        if (request.getMaxApiKeys() != null) {
            plan.setMaxApiKeys(request.getMaxApiKeys());
        }

        plan = planRepository.save(plan);
        log.info("Plan updated: {}", id);

        return mapToResponse(plan);
    }

    @Transactional
    public void deactivatePlan(UUID id) {
        log.info("Deactivating plan: {}", id);
        Plan plan = planRepository.findById(id)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + id));
        plan.setActive(false);
        planRepository.save(plan);
    }

    private PlanResponse mapToResponse(Plan plan) {
        return PlanResponse.builder()
                .id(plan.getId())
                .name(plan.getName())
                .description(plan.getDescription())
                .monthlyQuota(plan.getMonthlyQuota())
                .basePrice(plan.getBasePrice())
                .pricePerUnit(plan.getPricePerUnit())
                .overagePricePerUnit(plan.getOveragePricePerUnit())
                .type(plan.getType().name())
                .active(plan.getActive())
                .rateLimitPerSecond(plan.getRateLimitPerSecond())
                .rateLimitPerMinute(plan.getRateLimitPerMinute())
                .maxApiKeys(plan.getMaxApiKeys())
                .build();
    }
}
