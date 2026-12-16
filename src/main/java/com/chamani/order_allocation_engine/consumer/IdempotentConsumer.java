package com.chamani.order_allocation_engine.consumer;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Does the work of a message once, although the message may be delivered many times (docs/adr/0014).
 *
 * The remote call runs first, with no transaction open. Then one transaction inserts the {@code processed_message}
 * row and does the database work. A crash or failure in between leaves no row, so the redelivery repeats both: the
 * remote call therefore has to be idempotent by itself.
 */
@Component
public class IdempotentConsumer {

    public enum Outcome { PROCESSED, DUPLICATE }

    private final ProcessedMessageStore store;
    private final TransactionTemplate transaction;

    public IdempotentConsumer(ProcessedMessageStore store, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public Outcome process(UUID messageId, String eventType, Runnable remoteCall, Runnable databaseWork) {
        if (store.isProcessed(messageId)) {
            return Outcome.DUPLICATE;
        }
        remoteCall.run();
        return transaction.execute(status -> {
            if (!store.markProcessed(messageId, eventType)) {
                return Outcome.DUPLICATE;
            }
            databaseWork.run();
            return Outcome.PROCESSED;
        });
    }
}
