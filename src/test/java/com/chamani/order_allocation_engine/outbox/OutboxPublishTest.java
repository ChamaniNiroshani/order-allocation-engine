package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.model.InventoryItem;
import com.chamani.order_allocation_engine.repository.InventoryItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.RabbitMQContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Publishing to a real RabbitMQ. The scheduled relay is off: each test calls publishBatch() itself. */
@SpringBootTest(properties = {"management.tracing.enabled=true", "outbox.batch-size=10", "payment.fake.latency-ms=0"})
@AutoConfigureMockMvc
@AutoConfigureObservability(metrics = false)
@Import({TestcontainersConfiguration.class, OutboxPublishTest.Broker.class})
class OutboxPublishTest {

    private static final String QUEUE = "oae.events.inspect";

    @TestConfiguration(proxyBeanMethods = false)
    static class Broker {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return RabbitContainers.create();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private InventoryItemRepository inventory;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void emptyOutboxAndQueue() {
        OutboxRows.deleteAll(jdbc);
        amqpAdmin.initialize();
        amqpAdmin.purgeQueue(QUEUE, false);
    }

    private List<Message> receiveAll() {
        List<Message> messages = new ArrayList<>();
        Message message;
        while ((message = rabbit.receive(QUEUE, 2_000)) != null) {
            messages.add(message);
        }
        return messages;
    }

    @Test
    void aCommittedCheckout_isPublishedOnce_withRoutingKeyIdHeadersAndTrace() throws Exception {
        UUID itemId = inventory.save(new InventoryItem(10)).getItemId();
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        mockMvc.perform(post("/api/checkout")
                        .header("Idempotency-Key", "outbox-" + UUID.randomUUID())
                        .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemId\":\"" + itemId + "\",\"quantityRequested\":2}"))
                .andExpect(status().isCreated());
        List<UUID> ids = jdbc.queryForList("SELECT id FROM outbox_event ORDER BY created_at", UUID.class);

        assertThat(relay.publishBatch()).isEqualTo(new OutboxRelay.Result(3, 3, 0));
        assertThat(relay.publishBatch()).as("nothing is published twice").isEqualTo(new OutboxRelay.Result(0, 0, 0));

        List<Message> messages = receiveAll();
        assertThat(messages).extracting(m -> m.getMessageProperties().getReceivedRoutingKey())
                .containsExactlyInAnyOrder("OrderReserved", "OrderPaid", "OrderConfirmed");
        assertThat(messages).extracting(m -> m.getMessageProperties().getMessageId())
                .containsExactlyInAnyOrderElementsOf(ids.stream().map(UUID::toString).toList());
        assertThat(messages).allSatisfy(message -> {
            var properties = message.getMessageProperties();
            assertThat(properties.getReceivedExchange()).isEqualTo("oae.events");
            assertThat(properties.getContentType()).isEqualTo("application/json");
            assertThat((String) properties.getHeader("event-type")).isEqualTo(properties.getReceivedRoutingKey());
            assertThat((Integer) properties.getHeader("schema-version")).isEqualTo(1);
            assertThat((String) properties.getHeader("traceparent")).startsWith("00-" + traceId + "-");
            assertThat(new String(message.getBody())).contains(itemId.toString());
        });
        assertThat(OutboxRows.pending(jdbc)).isZero();
    }

    @Test
    void twoRelaysDrainingTogether_publishEveryEventExactlyOnce() throws Exception {
        for (int i = 0; i < 200; i++) {
            OutboxRows.insert(jdbc, "OrderReserved");
        }
        Runnable drain = () -> {
            while (relay.publishBatch().claimed() > 0) {
                // until nothing is left to claim
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CompletableFuture.allOf(CompletableFuture.runAsync(drain, pool), CompletableFuture.runAsync(drain, pool))
                    .get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(receiveAll()).extracting(m -> m.getMessageProperties().getMessageId()).hasSize(200).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("SELECT max(attempts) FROM outbox_event", Integer.class)).isEqualTo(1);
    }

    @Test
    void aFullInspectionQueue_dropsTheOldest_andKeepsTheNewest() {
        List<CorrelationData> sent = new ArrayList<>();
        // one channel for all of them: across several channels they would not arrive in this order
        rabbit.invoke(operations -> {
            for (int i = 1; i <= 1005; i++) {
                CorrelationData confirm = new CorrelationData(UUID.randomUUID().toString());
                operations.convertAndSend("oae.events", "OrderReserved", "message-" + i, confirm);
                sent.add(confirm);
            }
            return null;
        });
        // all 1005 must have arrived: the queue already holds 1000 before the last ones do
        sent.forEach(confirm -> assertThat(confirm.getFuture()).succeedsWithin(Duration.ofSeconds(30)));

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(amqpAdmin.getQueueInfo(QUEUE).getMessageCount()).isEqualTo(1000));
        assertThat(new String(rabbit.receive(QUEUE, 2_000).getBody())).as("1 to 5 were dropped").isEqualTo("message-6");
    }

    @Test
    void anUnroutableEvent_isNotMarkedPublished() {
        Binding binding = new Binding(QUEUE, Binding.DestinationType.QUEUE, "oae.events", "#", null);
        amqpAdmin.removeBinding(binding);
        try {
            UUID id = OutboxRows.insert(jdbc, "OrderReserved");

            assertThat(relay.publishBatch()).isEqualTo(new OutboxRelay.Result(1, 0, 1));

            assertThat(OutboxRows.row(jdbc, id).get("published_at")).isNull();
            assertThat((String) OutboxRows.row(jdbc, id).get("last_error")).contains("Unroutable");
        } finally {
            amqpAdmin.declareBinding(binding);
        }
    }
}
