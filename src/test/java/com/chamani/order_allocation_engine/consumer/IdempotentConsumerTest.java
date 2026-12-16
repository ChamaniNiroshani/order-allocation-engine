package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The processed_message key against a real Postgres. Same context as the other plain integration tests. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class IdempotentConsumerTest {

    @Autowired
    private IdempotentConsumer consumer;

    @Autowired
    private ProcessedMessageStore store;

    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger writes = new AtomicInteger();

    private IdempotentConsumer.Outcome process(UUID id) {
        return consumer.process(id, "ReservationExpired", calls::incrementAndGet, writes::incrementAndGet);
    }

    @Test
    void theSameMessageTwice_isWorkedOnOnce() {
        UUID id = UUID.randomUUID();

        assertThat(process(id)).isEqualTo(IdempotentConsumer.Outcome.PROCESSED);
        assertThat(process(id)).isEqualTo(IdempotentConsumer.Outcome.DUPLICATE);

        assertThat(calls).hasValue(1);
        assertThat(writes).hasValue(1);
    }

    @Test
    void failedDatabaseWork_rollsTheKeyBack_soTheRedeliveryDoesIt() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.process(id, "ReservationExpired", () -> { }, () -> {
            throw new IllegalStateException("database work failed");
        })).hasMessage("database work failed");

        assertThat(store.isProcessed(id)).isFalse();
        assertThat(process(id)).isEqualTo(IdempotentConsumer.Outcome.PROCESSED);
    }
}
