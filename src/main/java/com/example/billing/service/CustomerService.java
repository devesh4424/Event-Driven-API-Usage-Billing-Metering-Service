package com.example.billing.service;

import com.example.billing.domain.entity.Customer;
import com.example.billing.domain.entity.Plan;
import com.example.billing.dto.request.CreateCustomerRequest;
import com.example.billing.dto.request.UpdateCustomerRequest;
import com.example.billing.dto.response.CustomerResponse;
import com.example.billing.dto.response.PlanResponse;
import com.example.billing.exception.CustomerNotFoundException;
import com.example.billing.exception.DuplicateEmailException;
import com.example.billing.exception.PlanNotFoundException;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.PlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final PlanRepository planRepository;

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        log.info("Creating customer with email: {}", request.getEmail());

        if (customerRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateEmailException("Customer with email already exists: " + request.getEmail());
        }

        Plan plan;
        if (request.getPlanId() != null) {
            plan = planRepository.findById(request.getPlanId())
                    .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + request.getPlanId()));
        } else {
            plan = planRepository.findDefaultFreePlan()
                    .orElseThrow(() -> new PlanNotFoundException("Default free plan not found"));
        }

        Customer customer = Customer.builder()
                .email(request.getEmail())
                .name(request.getName())
                .companyName(request.getCompanyName())
                .plan(plan)
                .billingEmail(request.getBillingEmail() != null ? request.getBillingEmail() : request.getEmail())
                .taxId(request.getTaxId())
                .address(request.getAddress())
                .status(Customer.CustomerStatus.ACTIVE)
                .build();

        customer = customerRepository.save(customer);
        log.info("Customer created with ID: {}", customer.getId());

        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(UUID id) {
        Customer customer = customerRepository.findByIdWithPlan(id)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + id));
        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerByEmail(String email) {
        Customer customer = customerRepository.findByEmail(email)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found with email: " + email));
        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    public Page<CustomerResponse> getAllCustomers(Pageable pageable) {
        return customerRepository.findAll(pageable).map(this::mapToResponse);
    }

    @Transactional
    public CustomerResponse updateCustomer(UUID id, UpdateCustomerRequest request) {
        log.info("Updating customer: {}", id);

        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + id));

        if (request.getName() != null) {
            customer.setName(request.getName());
        }
        if (request.getCompanyName() != null) {
            customer.setCompanyName(request.getCompanyName());
        }
        if (request.getPlanId() != null) {
            Plan plan = planRepository.findById(request.getPlanId())
                    .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + request.getPlanId()));
            customer.setPlan(plan);
        }
        if (request.getBillingEmail() != null) {
            customer.setBillingEmail(request.getBillingEmail());
        }
        if (request.getTaxId() != null) {
            customer.setTaxId(request.getTaxId());
        }
        if (request.getAddress() != null) {
            customer.setAddress(request.getAddress());
        }
        if (request.getStatus() != null) {
            customer.setStatus(Customer.CustomerStatus.valueOf(request.getStatus().toUpperCase()));
        }

        customer = customerRepository.save(customer);
        log.info("Customer updated: {}", id);

        return mapToResponse(customer);
    }

    @Transactional
    public void deleteCustomer(UUID id) {
        log.info("Deleting customer: {}", id);
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + id));
        customer.setStatus(Customer.CustomerStatus.CANCELLED);
        customerRepository.save(customer);
    }

    @Transactional
    public CustomerResponse changePlan(UUID customerId, UUID newPlanId) {
        log.info("Changing plan for customer {} to plan {}", customerId, newPlanId);

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("Customer not found: " + customerId));

        Plan newPlan = planRepository.findById(newPlanId)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + newPlanId));

        customer.setPlan(newPlan);
        customer = customerRepository.save(customer);

        log.info("Plan changed for customer {} to {}", customerId, newPlan.getName());
        return mapToResponse(customer);
    }

    private CustomerResponse mapToResponse(Customer customer) {
        Plan plan = customer.getPlan();
        return CustomerResponse.builder()
                .id(customer.getId())
                .email(customer.getEmail())
                .name(customer.getName())
                .companyName(customer.getCompanyName())
                .plan(PlanResponse.builder()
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
                        .build())
                .status(customer.getStatus().name())
                .billingEmail(customer.getBillingEmail())
                .taxId(customer.getTaxId())
                .address(customer.getAddress())
                .createdAt(customer.getCreatedAt())
                .updatedAt(customer.getUpdatedAt())
                .build();
    }
}
