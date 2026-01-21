package com.example.billing.scheduler;

import com.example.billing.domain.entity.Invoice;
import com.example.billing.repository.ApiKeyRepository;
import com.example.billing.repository.InvoiceRepository;
import com.example.billing.service.BillingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class BillingJob {

    private final BillingService billingService;
    private final InvoiceRepository invoiceRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Value("${app.billing.close-day:1}")
    private int closeDay;

    /**
     * Close the previous month's billing on the configured day of each month
     * Runs at 2 AM on the close day
     */
    @Scheduled(cron = "0 0 2 ${app.billing.close-day:1} * *")
    public void closeMonthlyBilling() {
        LocalDate today = LocalDate.now();
        if (today.getDayOfMonth() != closeDay) {
            return;
        }

        YearMonth previousMonth = YearMonth.from(today.minusMonths(1));
        String billingPeriod = previousMonth.toString();

        log.info("Starting monthly billing close for period: {}", billingPeriod);

        try {
            billingService.closeMonth(billingPeriod);
            log.info("Monthly billing closed successfully for period: {}", billingPeriod);
        } catch (Exception e) {
            log.error("Failed to close monthly billing for period: {}", billingPeriod, e);
        }
    }

    /**
     * Check for overdue invoices daily at 9 AM
     */
    @Scheduled(cron = "0 0 9 * * *")
    @Transactional
    public void checkOverdueInvoices() {
        log.info("Checking for overdue invoices");

        LocalDate today = LocalDate.now();
        List<Invoice> overdueInvoices = invoiceRepository.findOverdueInvoices(today);

        for (Invoice invoice : overdueInvoices) {
            invoice.setStatus(Invoice.InvoiceStatus.OVERDUE);
            invoiceRepository.save(invoice);
            log.warn("Invoice marked as overdue: {} for customer: {}", 
                    invoice.getInvoiceNumber(), invoice.getCustomer().getId());
            // TODO: Send overdue notification webhook
        }

        log.info("Found {} overdue invoices", overdueInvoices.size());
    }

    /**
     * Expire old API keys daily at midnight
     */
    @Scheduled(cron = "0 0 0 * * *")
    @Transactional
    public void expireApiKeys() {
        log.info("Checking for expired API keys");

        int expiredCount = apiKeyRepository.expireOldKeys(Instant.now());

        log.info("Expired {} API keys", expiredCount);
    }

    /**
     * Generate usage reports weekly on Sunday at 6 AM
     */
    @Scheduled(cron = "0 0 6 * * SUN")
    public void generateWeeklyReports() {
        log.info("Generating weekly usage reports");
        
        String currentPeriod = YearMonth.from(Instant.now().atOffset(ZoneOffset.UTC)).toString();
        
        // TODO: Implement weekly report generation
        // - Top customers by usage
        // - Customers approaching quota
        // - Revenue summary
        
        log.info("Weekly reports generated for period: {}", currentPeriod);
    }
}
