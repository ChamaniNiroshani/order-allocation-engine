package com.chamani.order_allocation_engine.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes published events older than outbox.retention, so the table does not grow for ever. Pending rows stay. */
@Component
public class OutboxCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanupJob.class);

    private final OutboxStore store;
    private final OutboxProperties properties;

    public OutboxCleanupJob(OutboxStore store, OutboxProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${outbox.cleanup-interval:1h}", initialDelayString = "${outbox.cleanup-interval:1h}")
    public void scheduledRun() {
        try {
            deleteExpired();
        } catch (RuntimeException e) {
            log.warn("Outbox cleanup failed, will retry on the next run", e);
        }
    }

    /** @return how many rows were deleted */
    public int deleteExpired() {
        int deleted = store.deletePublishedOlderThan(properties.retention());
        if (deleted > 0) {
            log.info("Deleted {} published outbox events older than {}", deleted, properties.retention());
        }
        return deleted;
    }
}
