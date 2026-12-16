package com.chamani.order_allocation_engine.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Takes events off {@code oae.refunds}. A message is acknowledged only after its database work has committed, so a
 * crash before that means it is delivered again. consumer.enabled=false leaves the messages in the queue.
 *
 * A failed message is moved to a retry queue or the dead-letter queue ({@link FailedMessageRouter}) and then
 * acknowledged, so it does not block the ones behind it.
 */
@Component
public class RefundEventListener {

    public static final String ID = "refundEvents";

    /** Pause before a message that could not be moved goes back to the queue, so it does not spin. */
    private static final long REQUEUE_PAUSE_MILLIS = 1000;

    private final RefundEventHandler handler;
    private final ObjectMapper objectMapper;

    private final FailedMessageRouter router;

    private final ConsumerMetrics metrics;

    public RefundEventListener(RefundEventHandler handler, ObjectMapper objectMapper, FailedMessageRouter router,
                               ConsumerMetrics metrics) {
        this.metrics = metrics;
        this.router = router;
        this.handler = handler;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(id = ID, queues = ConsumerRabbitConfiguration.QUEUE, ackMode = "MANUAL",
            autoStartup = "${consumer.enabled:true}")
    public void onMessage(Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            metrics.handled(handler.handle(EventMessage.parse(message, objectMapper)));
        } catch (InvalidMessageException e) {
            settle(channel, tag, router.deadLetter(message, e));
            return;
        } catch (RuntimeException e) {
            settle(channel, tag, router.retry(message, e));
            return;
        }
        channel.basicAck(tag, false);
    }

    private static void settle(Channel channel, long tag, boolean moved) throws IOException {
        if (moved) {
            channel.basicAck(tag, false);
            return;
        }
        try {
            Thread.sleep(REQUEUE_PAUSE_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        channel.basicNack(tag, false, true);
    }
}
