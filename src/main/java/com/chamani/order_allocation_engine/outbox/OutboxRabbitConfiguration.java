package com.chamani.order_allocation_engine.outbox;

import io.micrometer.observation.ObservationPredicate;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.support.ScheduledTaskObservationContext;

import java.util.ArrayList;
import java.util.List;

/**
 * The RabbitMQ topology and the relay's tracing rules. Nothing here connects at startup: the exchange and the queue are
 * declared when the first connection is opened, so the application starts without a broker.
 */
@Configuration
public class OutboxRabbitConfiguration {

    /** Topic exchange of the order events; the routing key is the event type. */
    public static final String EXCHANGE = "oae.events";

    /**
     * The exchange, and the inspection queue bound to everything. A topic exchange drops a message that no queue is
     * bound for, and still confirms it. Nothing consumes the queue, so it is bounded in age and length; when it is
     * full the oldest message is dropped (drop-head), so it holds the newest events.
     */
    @Bean
    Declarables outboxTopology(OutboxProperties properties) {
        TopicExchange exchange = new TopicExchange(EXCHANGE, true, false);
        List<Declarable> declarables = new ArrayList<>();
        declarables.add(exchange);
        OutboxProperties.InspectionQueue inspection = properties.inspectionQueue();
        if (inspection.enabled()) {
            Queue queue = QueueBuilder.durable(inspection.name())
                    .ttl(Math.toIntExact(inspection.ttl().toMillis()))
                    .maxLength(inspection.maxLength())
                    .overflow(QueueBuilder.Overflow.dropHead)
                    .build();
            Binding binding = BindingBuilder.bind(queue).to(exchange).with("#");
            declarables.add(queue);
            declarables.add(binding);
        }
        return new Declarables(declarables);
    }

    /**
     * The relay polls every second. Without this each poll would be a trace of its own (the scheduled task and its
     * queries) and bury the request traces. The span of a publish is created by the publisher and is not affected.
     */
    @Bean
    ObservationPredicate outboxPollingIsNotTraced() {
        return (name, context) -> {
            if (context instanceof ScheduledTaskObservationContext task) {
                return task.getTargetClass() != OutboxRelay.class;
            }
            return !(name.startsWith("jdbc.") && OutboxRelay.isPolling());
        };
    }
}
