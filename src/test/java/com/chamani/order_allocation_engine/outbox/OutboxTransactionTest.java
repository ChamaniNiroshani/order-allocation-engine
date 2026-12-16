package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.model.InventoryItem;
import com.chamani.order_allocation_engine.model.OrderStatus;
import com.chamani.order_allocation_engine.repository.InventoryItemRepository;
import com.chamani.order_allocation_engine.repository.OrderRepository;
import com.chamani.order_allocation_engine.saga.CheckoutSteps;
import com.chamani.order_allocation_engine.saga.ReservationExpiryJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The writing side and the claim query, against a real Postgres. No broker. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OutboxTransactionTest {

    @Autowired
    private CheckoutSteps steps;

    @Autowired
    private ReservationExpiryJob expiryJob;

    @Autowired
    private OutboxStore store;

    @Autowired
    private OutboxWriter writer;

    @Autowired
    private OutboxCleanupJob cleanup;

    @Autowired
    private InventoryItemRepository inventory;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void emptyOutbox() {
        OutboxRows.deleteAll(jdbc);
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private UUID reserve(int available, int quantity) {
        UUID itemId = inventory.save(new InventoryItem(available)).getItemId();
        return steps.reserve(itemId, quantity, "outbox-" + UUID.randomUUID(), "hash").order().getOrderId();
    }

    @Test
    void aRolledBackBusinessTransaction_leavesNoEvent() {
        UUID itemId = inventory.save(new InventoryItem(10)).getItemId();
        String key = "outbox-" + UUID.randomUUID();

        transaction().executeWithoutResult(status -> {
            steps.reserve(itemId, 2, key, "hash");
            assertThat(OutboxRows.pending(jdbc)).as("written inside the transaction").isEqualTo(1);
            status.setRollbackOnly();
        });

        assertThat(orders.findByIdempotencyKey(key)).isEmpty();
        assertThat(OutboxRows.pending(jdbc)).isZero();
    }

    @Test
    void anEventCannotBeWrittenOutsideATransaction() {
        UUID orderId = reserve(10, 1);

        assertThatThrownBy(() -> writer.write(OutboxEventType.ORDER_RESERVED, orders.findById(orderId).orElseThrow()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void everySagaTransition_writesItsEvent() {
        UUID confirmed = reserve(10, 1);
        steps.recordPayment(confirmed, "pay-1");
        steps.confirm(confirmed);

        UUID cancelled = reserve(10, 1);
        steps.compensate(cancelled, "declined");
        steps.compensate(cancelled, "declined");            // a no-op: no second event
        steps.recordRefund(cancelled);

        UUID failed = reserve(1, 2);

        UUID expired = reserve(10, 1);
        jdbc.update("UPDATE orders SET reserved_at = now() - interval '1 hour' WHERE order_id = ?", expired);
        expiryJob.expireStale();

        assertThat(OutboxRows.eventTypes(jdbc, confirmed)).containsExactly("OrderReserved", "OrderPaid", "OrderConfirmed");
        assertThat(OutboxRows.eventTypes(jdbc, cancelled)).containsExactly("OrderReserved", "OrderCancelled", "PaymentRefunded");
        assertThat(OutboxRows.eventTypes(jdbc, failed)).containsExactly("OrderFailed");
        assertThat(OutboxRows.eventTypes(jdbc, expired)).containsExactly("OrderReserved", "ReservationExpired");
        assertThat(orders.findById(expired).orElseThrow().getStatus()).isEqualTo(OrderStatus.EXPIRED);
        steps.recordPayment(expired, "pay-late");           // approved after the order had expired
        assertThat(OutboxRows.eventTypes(jdbc, expired))
                .containsExactly("OrderReserved", "ReservationExpired", "LatePaymentReceived");
        assertThat(jdbc.queryForObject("SELECT payload ->> 'status' FROM outbox_event WHERE aggregate_id = ? "
                + "AND event_type = 'OrderCancelled'", String.class, cancelled)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE payload::text LIKE '%outbox-%'", Long.class))
                .as("no idempotency key in any payload").isZero();
    }

    @Test
    void twoRelays_neverClaimTheSameRow() throws Exception {
        for (int i = 0; i < 10; i++) {
            OutboxRows.insert(jdbc, "OrderReserved");
        }

        transaction().executeWithoutResult(status -> {
            List<UUID> first = store.claimPending(4).stream().map(OutboxEvent::id).toList();
            // a second relay, in its own transaction, while the first still holds its rows
            List<UUID> second = CompletableFuture
                    .supplyAsync(() -> transaction().execute(inner ->
                            store.claimPending(100).stream().map(OutboxEvent::id).toList()))
                    .orTimeout(10, TimeUnit.SECONDS)          // SKIP LOCKED: it must not wait for the first
                    .join();

            assertThat(first).hasSize(4);
            assertThat(second).hasSize(6).doesNotContainAnyElementsOf(first);
        });
    }

    @Test
    void cleanup_deletesOnlyOldPublishedRows() {
        UUID old = OutboxRows.insert(jdbc, "OrderReserved");
        UUID recent = OutboxRows.insert(jdbc, "OrderReserved");
        UUID pendingAndOld = OutboxRows.insert(jdbc, "OrderReserved");
        jdbc.update("UPDATE outbox_event SET published_at = now() - interval '8 days' WHERE id = ?", old);
        jdbc.update("UPDATE outbox_event SET published_at = now() - interval '6 days' WHERE id = ?", recent);
        jdbc.update("UPDATE outbox_event SET created_at = now() - interval '30 days' WHERE id = ?", pendingAndOld);

        assertThat(cleanup.deleteExpired()).isEqualTo(1);

        assertThat(jdbc.queryForList("SELECT id FROM outbox_event", UUID.class)).containsExactlyInAnyOrder(recent, pendingAndOld);
    }

    @Test
    void backoff_doublesUpToTheMaximum() {
        OutboxProperties properties = new org.springframework.boot.context.properties.bind.Binder(
                new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(java.util.Map.of()))
                .bindOrCreate("outbox", OutboxProperties.class);

        assertThat(properties.retention()).isEqualTo(Duration.ofDays(7));
        assertThat(List.of(1, 2, 3, 6, 100).stream().map(properties::backoffAfter))
                .containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4),
                        Duration.ofSeconds(30), Duration.ofSeconds(30));
    }
}
