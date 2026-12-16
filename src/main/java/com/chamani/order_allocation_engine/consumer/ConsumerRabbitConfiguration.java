package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.outbox.OutboxEventType;
import com.chamani.order_allocation_engine.outbox.OutboxRabbitConfiguration;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * The consumer's queue on {@code oae.events} (docs/adr/0014), bound only to the events that mean money may be owed.
 * It is declared by every instance, also one with consumer.enabled=false, so that events wait in it until a consumer
 * runs instead of being dropped by the topic exchange.
 */
@Configuration
public class ConsumerRabbitConfiguration {

    public static final String QUEUE = "oae.refunds";

    /** The events the consumer handles; also the routing keys the queue is bound to. */
    public static final List<OutboxEventType> EVENTS =
            List.of(OutboxEventType.RESERVATION_EXPIRED, OutboxEventType.LATE_PAYMENT_RECEIVED);

    @Bean
    Declarables consumerTopology() {
        TopicExchange exchange = new TopicExchange(OutboxRabbitConfiguration.EXCHANGE, true, false);
        Queue queue = QueueBuilder.durable(QUEUE).build();
        List<Declarable> declarables = new ArrayList<>(List.of(exchange, queue));
        for (OutboxEventType event : EVENTS) {
            Binding binding = BindingBuilder.bind(queue).to(exchange).with(event.wireName());
            declarables.add(binding);
        }
        return new Declarables(declarables);
    }
}
