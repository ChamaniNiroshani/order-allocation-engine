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

import java.time.Duration;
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

    /** Messages that could not be processed. Nothing consumes it and nothing expires: a person looks and replays. */
    public static final String DEAD_LETTER_QUEUE = "oae.events.dlq";

    /** The events the consumer handles; also the routing keys the queue is bound to. */
    public static final List<OutboxEventType> EVENTS =
            List.of(OutboxEventType.RESERVATION_EXPIRED, OutboxEventType.LATE_PAYMENT_RECEIVED);

    /** A message waits here for {@code delay}, then the broker moves it back to {@link #QUEUE}. */
    public static String retryQueue(Duration delay) {
        return QUEUE + ".retry." + delay.toMillis() + "ms";
    }

    @Bean
    Declarables consumerTopology(ConsumerProperties properties) {
        TopicExchange exchange = new TopicExchange(OutboxRabbitConfiguration.EXCHANGE, true, false);
        // "" is the default exchange: it delivers to the queue named by the routing key
        Queue queue = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(DEAD_LETTER_QUEUE)
                .build();
        List<Declarable> declarables = new ArrayList<>(List.of(exchange, queue, QueueBuilder.durable(DEAD_LETTER_QUEUE).build()));
        // one queue per delay: RabbitMQ expires only the head of a queue, so mixed delays would block each other
        properties.retryDelays().stream().distinct().forEach(delay -> declarables.add(QueueBuilder.durable(retryQueue(delay))
                .ttl(Math.toIntExact(delay.toMillis()))
                .deadLetterExchange("")
                .deadLetterRoutingKey(QUEUE)
                .build()));
        for (OutboxEventType event : EVENTS) {
            Binding binding = BindingBuilder.bind(queue).to(exchange).with(event.wireName());
            declarables.add(binding);
        }
        return new Declarables(declarables);
    }
}
