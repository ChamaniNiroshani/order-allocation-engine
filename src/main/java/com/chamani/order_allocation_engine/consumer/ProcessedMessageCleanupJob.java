package com.chamani.order_allocation_engine.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Deletes processed_message rows older than consumer.processed-retention, so the table does not grow for ever. The
 * retention has to be longer than the time a message can wait to be redelivered or replayed.
 */
@Component
public class ProcessedMessageCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ProcessedMessageCleanupJob.class);

    private final ProcessedMessageStore store;
    private final Duration retention;

    public ProcessedMessageCleanupJob(ProcessedMessageStore store,
                                      @Value("${consumer.processed-retention:30d}") Duration retention) {
        this.store = store;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${consumer.cleanup-interval:1h}", initialDelayString = "${consumer.cleanup-interval:1h}")
    public void scheduledRun() {
        try {
            int deleted = store.deleteOlderThan(retention);
            if (deleted > 0) {
                log.info("Deleted {} processed_message rows older than {}", deleted, retention);
            }
        } catch (RuntimeException e) {
            log.warn("processed_message cleanup failed, will retry on the next run", e);
        }
    }
}
