package com.chamani.order_allocation_engine.outbox;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads and writes outbox_event directly. The test database is shared, so each test starts by emptying the table. */
final class OutboxRows {

    private OutboxRows() {
    }

    static void deleteAll(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM outbox_event");
    }

    static UUID insert(JdbcTemplate jdbc, String eventType) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO outbox_event (id, aggregate_type, aggregate_id, event_type, schema_version, payload)
                VALUES (?, 'Order', ?, ?, 1, '{}'::jsonb)
                """, id, UUID.randomUUID(), eventType);
        return id;
    }

    static List<String> eventTypes(JdbcTemplate jdbc, UUID orderId) {
        return jdbc.queryForList("SELECT event_type FROM outbox_event WHERE aggregate_id = ? ORDER BY created_at",
                String.class, orderId);
    }

    static long pending(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE published_at IS NULL", Long.class);
    }

    static Map<String, Object> row(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForMap("""
                SELECT attempts, last_error, published_at,
                       extract(epoch FROM next_attempt_at - clock_timestamp()) AS retry_in_seconds
                  FROM outbox_event WHERE id = ?
                """, id);
    }
}
