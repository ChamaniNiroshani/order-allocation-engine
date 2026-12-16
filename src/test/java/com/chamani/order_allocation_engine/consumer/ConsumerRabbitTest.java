package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.model.InventoryItem;
import com.chamani.order_allocation_engine.outbox.OutboxRelay;
import com.chamani.order_allocation_engine.payment.FakePaymentGateway;
import com.chamani.order_allocation_engine.repository.InventoryItemRepository;
import com.chamani.order_allocation_engine.repository.OrderRepository;
import com.chamani.order_allocation_engine.repository.TransactionLogRepository;
import com.chamani.order_allocation_engine.saga.CheckoutSteps;
import com.chamani.order_allocation_engine.saga.ReservationExpiryJob;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * The consumer against a real RabbitMQ, from the expiry to the refund. The relay is off: tests publish with
 * publishBatch(). Retry delays are short.
 */
@SpringBootTest(properties = {"consumer.enabled=true", "consumer.retry-delays=200ms,400ms", "payment.fake.latency-ms=0"})
@Import({TestcontainersConfiguration.class, ConsumerRabbitTest.Broker.class})
class ConsumerRabbitTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @TestConfiguration(proxyBeanMethods = false)
    static class Broker {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.3.9-management-alpine")
                    .asCompatibleSubstituteFor("rabbitmq"));
        }
    }

    /** An expired order whose payment was taken: the gap of #28. */
    private record Expired(UUID orderId, String key) {
    }

    @Autowired
    private CheckoutSteps steps;
    @Autowired
    private ReservationExpiryJob job;
    @Autowired
    private OutboxRelay relay;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private AmqpAdmin amqpAdmin;
    @Autowired
    private RabbitListenerEndpointRegistry listeners;
    @Autowired
    private ConsumerMetrics consumerMetrics;
    @Autowired
    private MeterRegistry meters;
    @Autowired
    private InventoryItemRepository inventory;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private TransactionLogRepository transactionLog;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private FakePaymentGateway gateway;

    /** The database is shared: nothing another test left behind may reach this broker. */
    @BeforeEach
    void startClean() {
        job.expireStale();
        jdbc.update("DELETE FROM outbox_event");
        amqpAdmin.initialize();
        amqpAdmin.purgeQueue(ConsumerRabbitConfiguration.QUEUE, false);
        amqpAdmin.purgeQueue(ConsumerRabbitConfiguration.DEAD_LETTER_QUEUE, false);
    }

    private Expired chargedThenExpired() {
        UUID itemId = inventory.save(new InventoryItem(10)).getItemId();
        String key = "consumer-" + UUID.randomUUID();
        UUID orderId = steps.reserve(itemId, 1, key, "hash").order().getOrderId();
        gateway.charge(orderId, BigDecimal.TEN, key);      // charged, then the process died
        jdbc.update("UPDATE orders SET reserved_at = now() - interval '10 minutes' WHERE order_id = ?", orderId);
        job.expireStale();
        return new Expired(orderId, key);
    }

    /** Publishes the order's ReservationExpired row again: the same message-id, as a relay does after a lost confirm. */
    private void publishAgain(UUID orderId) {
        jdbc.update("UPDATE outbox_event SET published_at = NULL WHERE aggregate_id = ? AND event_type = 'ReservationExpired'",
                orderId);
        relay.publishBatch();
    }

    private List<String> actions(UUID orderId) {
        return transactionLog.findByEntityIdOrderByTimestampAsc(orderId).stream().map(l -> l.getAction()).toList();
    }

    private long processed(UUID orderId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_message p JOIN outbox_event e ON e.id = p.message_id "
                + "WHERE e.aggregate_id = ?", Long.class, orderId);
    }

    private double count(String meter, String... tags) {
        return meters.get(meter).tags(tags).counter().count();
    }

    private void awaitRefundRecorded(UUID orderId) {
        await().atMost(WAIT).untilAsserted(() -> assertThat(actions(orderId)).contains("REFUND_REQUESTED"));
    }

    private Message awaitDeadLetter() {
        Message message = rabbit.receive(ConsumerRabbitConfiguration.DEAD_LETTER_QUEUE, WAIT.toMillis());
        assertThat(message).as("a message in the dead-letter queue").isNotNull();
        return message;
    }

    @Test
    void anEvent_isProcessedOnce() {
        double consumed = count(ConsumerMetrics.CONSUMED);
        Expired order = chargedThenExpired();

        relay.publishBatch();

        awaitRefundRecorded(order.orderId());
        await().atMost(WAIT).untilAsserted(() -> assertThat(count(ConsumerMetrics.CONSUMED)).isEqualTo(consumed + 1));
        verify(gateway, times(1)).refund(order.key());
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
        assertThat(processed(order.orderId())).isEqualTo(1);
    }

    /** Also the #28 scenario end to end: charged, expired, refunded exactly once although the event arrives twice. */
    @Test
    void theSameMessageTwice_refundsOnce() {
        double duplicates = count(ConsumerMetrics.DUPLICATES);
        Expired order = chargedThenExpired();
        verify(gateway, never()).refund(any());
        relay.publishBatch();
        awaitRefundRecorded(order.orderId());

        publishAgain(order.orderId());

        await().atMost(WAIT).untilAsserted(() -> assertThat(count(ConsumerMetrics.DUPLICATES)).isEqualTo(duplicates + 1));
        verify(gateway, times(1)).refund(order.key());
        assertThat(gateway.chargeCount(order.key())).isEqualTo(1);
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
        assertThat(actions(order.orderId())).containsExactly("PENDING->RESERVED", "RESERVED->EXPIRED", "REFUND_REQUESTED");
    }

    @Test
    void aFailureThatPasses_isRetried_andTheWorkIsDoneOnce() {
        double retried = count(ConsumerMetrics.RETRIED);
        Expired order = chargedThenExpired();
        doThrow(new IllegalStateException("gateway down")).doCallRealMethod().when(gateway).refund(order.key());

        relay.publishBatch();

        awaitRefundRecorded(order.orderId());
        verify(gateway, times(2)).refund(order.key());
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
        assertThat(count(ConsumerMetrics.RETRIED)).isEqualTo(retried + 1);
        assertThat(actions(order.orderId())).containsOnlyOnce("REFUND_REQUESTED");
    }

    @Test
    void aMessageThatKeepsFailing_isDeadLetteredAfterTheLastRetry_andCanBeReplayed() {
        double exhausted = count(ConsumerMetrics.DEAD_LETTERED, "reason", "exhausted");
        Expired order = chargedThenExpired();
        doThrow(new IllegalStateException("gateway down")).when(gateway).refund(order.key());

        relay.publishBatch();

        await().atMost(WAIT).untilAsserted(() -> {
            consumerMetrics.refresh();
            assertThat(meters.get(ConsumerMetrics.DLQ_DEPTH).gauge().value()).isEqualTo(1);
        });
        Message dead = awaitDeadLetter();
        verify(gateway, times(3)).refund(order.key());                 // the first delivery and two retries
        assertThat((Object) dead.getMessageProperties().getHeader(FailedMessageRouter.HEADER_ATTEMPTS)).isEqualTo(3);
        assertThat(count(ConsumerMetrics.DEAD_LETTERED, "reason", "exhausted")).isEqualTo(exhausted + 1);
        assertThat(processed(order.orderId())).isZero();

        // replay by hand, once the cause is fixed: publish the message to the consumer's queue
        doCallRealMethod().when(gateway).refund(order.key());
        rabbit.send("", ConsumerRabbitConfiguration.QUEUE, MessageBuilder.fromMessage(dead)
                .removeHeader(FailedMessageRouter.HEADER_ATTEMPTS).build());

        awaitRefundRecorded(order.orderId());
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
    }

    @Test
    void aMessageThatCanNeverSucceed_isDeadLetteredAtOnce() {
        double invalid = count(ConsumerMetrics.DEAD_LETTERED, "reason", "invalid");
        double retried = count(ConsumerMetrics.RETRIED);

        publishRaw("not json", 1);
        publishRaw("{\"orderId\":\"" + UUID.randomUUID() + "\"}", 99);        // unknown schema version
        publishRaw("{\"orderId\":\"" + UUID.randomUUID() + "\"}", 1);         // unknown order

        for (int i = 0; i < 3; i++) {
            assertThat((Object) awaitDeadLetter().getMessageProperties().getHeader(FailedMessageRouter.HEADER_ATTEMPTS))
                    .isEqualTo(1);
        }
        assertThat(count(ConsumerMetrics.DEAD_LETTERED, "reason", "invalid")).isEqualTo(invalid + 3);
        assertThat(count(ConsumerMetrics.RETRIED)).isEqualTo(retried);
        verify(gateway, never()).refund(any());
    }

    private void publishRaw(String body, int schemaVersion) {
        rabbit.send("oae.events", "ReservationExpired", MessageBuilder
                .withBody(body.getBytes(StandardCharsets.UTF_8))
                .setMessageId(UUID.randomUUID().toString())
                .setHeader("event-type", "ReservationExpired")
                .setHeader("schema-version", schemaVersion)
                .build());
    }

    @Test
    void whileTheConsumerIsStopped_theMessageWaitsInTheQueue() {
        Expired order = chargedThenExpired();
        var container = listeners.getListenerContainer(RefundEventListener.ID);
        container.stop();
        try {
            relay.publishBatch();
            await().atMost(WAIT).untilAsserted(() -> assertThat(
                    amqpAdmin.getQueueInfo(ConsumerRabbitConfiguration.QUEUE).getMessageCount()).isEqualTo(1));
            verify(gateway, never()).refund(any());
        } finally {
            container.start();
        }

        awaitRefundRecorded(order.orderId());
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
    }

    @Test
    void aLatePayment_isRefundedByTheConsumer_evenIfTheSagaNeverDid() {
        Expired order = chargedThenExpired();
        steps.recordPayment(order.orderId(), "pay-late");       // too late; the app dies before its own refund

        relay.publishBatch();

        await().atMost(WAIT).untilAsserted(() -> assertThat(actions(order.orderId()))
                .contains("PAYMENT_REFUNDED", "REFUND_REQUESTED"));
        assertThat(orders.findById(order.orderId()).orElseThrow().getFailureReason()).contains("payment refunded");
        assertThat(gateway.refundCount(order.key())).isEqualTo(1);
    }
}
