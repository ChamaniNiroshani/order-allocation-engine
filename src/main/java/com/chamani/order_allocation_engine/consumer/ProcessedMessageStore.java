package com.chamani.order_allocation_engine.consumer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;

/** The SQL of {@code processed_message}. */
@Repository
public class ProcessedMessageStore {

    private final JdbcTemplate jdbc;

    public ProcessedMessageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isProcessed(UUID messageId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM processed_message WHERE message_id = ?)", Boolean.class, messageId));
    }

    /**
     * Claims the message for the caller's transaction. A concurrent claim of the same id waits for that transaction
     * to end. MANDATORY: the row must commit or roll back together with the work.
     *
     * @return false if the message was already processed
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markProcessed(UUID messageId, String eventType) {
        return jdbc.update("INSERT INTO processed_message (message_id, event_type) VALUES (?, ?) ON CONFLICT DO NOTHING",
                messageId, eventType) == 1;
    }

    /** @return how many rows older than {@code retention} were deleted */
    @Transactional
    public int deleteOlderThan(Duration retention) {
        return jdbc.update("DELETE FROM processed_message WHERE processed_at < now() - ? * interval '1 millisecond'",
                retention.toMillis());
    }
}
