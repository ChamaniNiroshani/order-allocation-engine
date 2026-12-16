package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What the relay records when publishing fails. The publisher is a mock, so no broker is needed. */
@SpringBootTest(properties = {"outbox.initial-backoff=1m", "outbox.max-backoff=1h"})
@Import(TestcontainersConfiguration.class)
class OutboxFailureTest {

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MeterRegistry meters;

    @MockitoBean
    private OutboxPublisher publisher;

    @BeforeEach
    void emptyOutbox() {
        OutboxRows.deleteAll(jdbc);
    }

    private static double seconds(Map<String, Object> row) {
        return ((BigDecimal) row.get("retry_in_seconds")).doubleValue();
    }

    private void makeDue(UUID id) {
        jdbc.update("UPDATE outbox_event SET next_attempt_at = now() WHERE id = ?", id);
    }

    @Test
    void aFailedPublish_recordsAttemptsAndError_andBacksOffExponentially() {
        UUID id = OutboxRows.insert(jdbc, "OrderReserved");
        when(publisher.publish(any())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("nacked")));
        double failuresBefore = meters.get(OutboxMetrics.PUBLISH_FAILURES).counter().count();

        assertThat(relay.publishBatch()).isEqualTo(new OutboxRelay.Result(1, 0, 1));

        Map<String, Object> first = OutboxRows.row(jdbc, id);
        assertThat(first.get("attempts")).isEqualTo(1);
        assertThat((String) first.get("last_error")).contains("nacked");
        assertThat(first.get("published_at")).isNull();
        assertThat(seconds(first)).isBetween(50.0, 60.0);
        assertThat(relay.publishBatch().claimed()).as("not due yet").isZero();

        makeDue(id);
        relay.publishBatch();
        Map<String, Object> second = OutboxRows.row(jdbc, id);
        assertThat(second.get("attempts")).isEqualTo(2);
        assertThat(seconds(second)).isBetween(110.0, 120.0);
        assertThat(meters.get(OutboxMetrics.PUBLISH_FAILURES).counter().count() - failuresBefore).isEqualTo(2);

        when(publisher.publish(any())).thenReturn(CompletableFuture.completedFuture(null));
        makeDue(id);
        assertThat(relay.publishBatch()).isEqualTo(new OutboxRelay.Result(1, 1, 0));
        Map<String, Object> published = OutboxRows.row(jdbc, id);
        assertThat(published.get("published_at")).isNotNull();
        assertThat(published.get("last_error")).isNull();
    }

    @Test
    void withNoBroker_oneAttemptPerBatch_andTheOtherRowsStayDue() {
        OutboxRows.insert(jdbc, "OrderReserved");
        OutboxRows.insert(jdbc, "OrderPaid");
        when(publisher.publish(any())).thenThrow(new AmqpConnectException(new ConnectException("refused")));

        assertThat(relay.publishBatch()).isEqualTo(new OutboxRelay.Result(2, 0, 1));

        verify(publisher, times(1)).publish(any());
        assertThat(jdbc.queryForList("SELECT attempts FROM outbox_event ORDER BY created_at", Integer.class))
                .containsExactly(1, 0);
    }
}
