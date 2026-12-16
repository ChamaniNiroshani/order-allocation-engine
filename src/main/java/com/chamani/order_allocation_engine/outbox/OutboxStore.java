package com.chamani.order_allocation_engine.outbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The relay's SQL. Every method joins the caller's transaction: the row locks must outlive the publishing. */
@Repository
public class OutboxStore {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final JdbcTemplate jdbc;

    public OutboxStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Locks up to {@code limit} pending events that are due, oldest first. SKIP LOCKED: rows another instance has
     * claimed are passed over, so two relays never publish the same row at the same time.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<OutboxEvent> claimPending(int limit) {
        return jdbc.query("""
                        SELECT id, aggregate_id, event_type, schema_version, payload::text AS payload, traceparent,
                               created_at, attempts
                          FROM outbox_event
                         WHERE published_at IS NULL AND next_attempt_at <= now()
                         ORDER BY created_at
                         LIMIT ?
                           FOR UPDATE SKIP LOCKED
                        """,
                (rs, row) -> new OutboxEvent(
                        rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        rs.getString("event_type"),
                        rs.getInt("schema_version"),
                        rs.getString("payload"),
                        rs.getString("traceparent"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getInt("attempts")),
                limit);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markPublished(UUID id) {
        jdbc.update("""
                UPDATE outbox_event SET published_at = clock_timestamp(), attempts = attempts + 1, last_error = NULL
                 WHERE id = ?
                """, id);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markFailed(UUID id, String error, Duration retryIn) {
        String shortened = error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
        jdbc.update("""
                UPDATE outbox_event
                   SET attempts = attempts + 1, last_error = ?,
                       next_attempt_at = clock_timestamp() + ? * interval '1 millisecond'
                 WHERE id = ?
                """, shortened, retryIn.toMillis(), id);
    }
}
