package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.model.InventoryItem;
import com.chamani.order_allocation_engine.repository.InventoryItemRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The scheduled relay against a broker that goes away and comes back. */
@SpringBootTest(properties = {"outbox.relay.enabled=true", "outbox.poll-interval=200ms",
        "outbox.initial-backoff=200ms", "outbox.max-backoff=1s", "payment.fake.latency-ms=0"})
@AutoConfigureMockMvc
@Import(OutboxBrokerDownTest.Containers.class)
// Closes the context afterwards, so that its scheduled relay stops. Closing also stops the context's containers, so this
// test has its own Postgres: it must not take the one the other tests share (TestcontainersConfiguration) down with it.
@DirtiesContext
class OutboxBrokerDownTest {

    private static final String QUEUE = "oae.events.inspect";

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgresContainer() {
            return new PostgreSQLContainer<>("postgres:18");
        }

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return RabbitContainers.create();
        }
    }

    @Autowired
    private RabbitMQContainer broker;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private InventoryItemRepository inventory;

    @Autowired
    private OutboxMetrics metrics;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private JdbcTemplate jdbc;

    private double gauge(String name) {
        metrics.refresh();
        return meters.get(name).gauge().value();
    }

    @Test
    void theApiKeepsWorking_eventsWait_andDrainWhenTheBrokerReturns() throws Exception {
        OutboxRows.deleteAll(jdbc);
        amqpAdmin.initialize();
        amqpAdmin.purgeQueue(QUEUE, false);
        UUID itemId = inventory.save(new InventoryItem(10)).getItemId();
        double publishedBefore = meters.get(OutboxMetrics.PUBLISHED).counter().count();

        broker.execInContainer("rabbitmqctl", "stop_app");
        try {
            mockMvc.perform(post("/api/checkout")
                            .header("Idempotency-Key", "outbox-" + UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"itemId\":\"" + itemId + "\",\"quantityRequested\":1}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"));
            for (String path : List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
                mockMvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
            }

            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM outbox_event WHERE attempts > 0 AND last_error IS NOT NULL", Long.class))
                    .isPositive());
            assertThat(OutboxRows.pending(jdbc)).isEqualTo(3);
            assertThat(gauge(OutboxMetrics.PENDING)).isEqualTo(3);
            assertThat(gauge(OutboxMetrics.OLDEST_PENDING_AGE)).isPositive();
        } finally {
            broker.execInContainer("rabbitmqctl", "start_app");
        }

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(OutboxRows.pending(jdbc)).isZero());
        List<Message> messages = new ArrayList<>();
        Message message;
        while ((message = rabbit.receive(QUEUE, 2_000)) != null) {
            messages.add(message);
        }
        assertThat(messages).extracting(m -> m.getMessageProperties().getReceivedRoutingKey())
                .containsExactlyInAnyOrder("OrderReserved", "OrderPaid", "OrderConfirmed");
        assertThat(meters.get(OutboxMetrics.PUBLISHED).counter().count() - publishedBefore).isEqualTo(3);
        assertThat(gauge(OutboxMetrics.PENDING)).isZero();
        assertThat(gauge(OutboxMetrics.OLDEST_PENDING_AGE)).isZero();
    }
}
