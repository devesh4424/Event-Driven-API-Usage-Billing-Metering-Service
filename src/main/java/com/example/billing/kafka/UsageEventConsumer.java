package com.example.billing.kafka;

import com.example.billing.dto.request.UsageEventRequest;
import com.example.billing.exception.DuplicateEventException;
import com.example.billing.service.UsageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@Component
@RequiredArgsConstructor
@Slf4j
public class UsageEventConsumer {

    private final UsageService usageService;
    private final AtomicLong processedCount = new AtomicLong(0);
    private final AtomicLong errorCount = new AtomicLong(0);

    @KafkaListener(
            topics = "${app.usage.kafka-topic:usage-events}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void consumeUsageEvents(
            @Payload List<UsageEventRequest> events,
            @Header(KafkaHeaders.RECEIVED_PARTITION) List<Integer> partitions,
            @Header(KafkaHeaders.OFFSET) List<Long> offsets,
            Acknowledgment acknowledgment) {
        
        log.info("Received batch of {} usage events", events.size());
        
        int successCount = 0;
        int duplicateCount = 0;
        int failureCount = 0;

        for (int i = 0; i < events.size(); i++) {
            UsageEventRequest event = events.get(i);
            try {
                usageService.processUsageEvent(event);
                successCount++;
                processedCount.incrementAndGet();
            } catch (DuplicateEventException e) {
                duplicateCount++;
                log.debug("Duplicate event skipped: {}", event.getEventId());
            } catch (Exception e) {
                failureCount++;
                errorCount.incrementAndGet();
                log.error("Failed to process event: {} - {}", event.getEventId(), e.getMessage());
                // Continue processing other events - don't fail the batch
            }
        }

        // Acknowledge after processing the batch
        acknowledgment.acknowledge();
        
        log.info("Batch processing complete. Success: {}, Duplicates: {}, Failures: {}",
                successCount, duplicateCount, failureCount);
    }

    public long getProcessedCount() {
        return processedCount.get();
    }

    public long getErrorCount() {
        return errorCount.get();
    }
}
