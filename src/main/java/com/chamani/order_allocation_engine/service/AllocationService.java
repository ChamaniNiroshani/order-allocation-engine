package com.chamani.order_allocation_engine.service;

import com.chamani.order_allocation_engine.concurrency.AllocationProperties;
import com.chamani.order_allocation_engine.concurrency.DecrementResult;
import com.chamani.order_allocation_engine.concurrency.LockingMode;
import com.chamani.order_allocation_engine.concurrency.StockDecrementer;
import com.chamani.order_allocation_engine.demo.DemoContext;
import com.chamani.order_allocation_engine.exception.IdempotencyKeyReusedException;
import com.chamani.order_allocation_engine.idempotency.IdempotencyKeys;
import com.chamani.order_allocation_engine.idempotency.IdempotentFlow;
import com.chamani.order_allocation_engine.logging.OrderEvents;
import com.chamani.order_allocation_engine.model.Allocation;
import com.chamani.order_allocation_engine.model.Order;
import com.chamani.order_allocation_engine.model.OrderStatus;
import com.chamani.order_allocation_engine.repository.AllocationRepository;
import com.chamani.order_allocation_engine.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AllocationService {

    private final OrderRepository orderRepository;
    private final AllocationRepository allocationRepository;
    private final Map<LockingMode, StockDecrementer> decrementers;
    private final LockingMode configuredMode;
    private final OrderAuditService orderAudit;
    private final IdempotencyKeys idempotencyKeys;

    public AllocationService(OrderRepository orderRepository,
                              AllocationRepository allocationRepository,
                              List<StockDecrementer> decrementers,
                              AllocationProperties properties,
                              OrderAuditService orderAudit,
                              IdempotencyKeys idempotencyKeys) {
        this.idempotencyKeys = idempotencyKeys;
        this.orderRepository = orderRepository;
        this.allocationRepository = allocationRepository;
        this.orderAudit = orderAudit;
        this.decrementers = decrementers.stream().collect(Collectors.toMap(StockDecrementer::mode, Function.identity()));
        this.configuredMode = properties.lockingMode();
        if (!this.decrementers.containsKey(configuredMode)) {
            throw new IllegalStateException("No StockDecrementer for allocation.locking-mode=" + configuredMode);
        }
    }

    /**
     * allocation.locking-mode, unless the demo console asked for another one on this request. DemoContext is empty
     * whenever demo.enabled is false, so then this is always the configured mode.
     */
    private StockDecrementer stockDecrementer() {
        return decrementers.get(DemoContext.lockingMode().orElse(configuredMode));
    }

    /**
     * Allocates stock for an order.
     * Insufficient stock is a normal business outcome, not an error: the order is saved as FAILED
     * (with a reason) and returned, so the transaction commits and the rejection is recorded.
     * Throwing here would roll the whole transaction back and the FAILED order would vanish.
     */
    @Transactional
    public Order allocate(UUID itemId, Integer quantityRequested, String idempotencyKey) {

        String requestHash = RequestHash.of(itemId, quantityRequested);

        // Replay check BEFORE touching stock, so a retried key never decrements twice. Two
        // concurrent first-time requests with the same key can both miss here; the unique
        // constraint on the key settles that (see OrderAllocationFacade). A key another flow used is refused.
        if (idempotencyKeys.isUsedBy(idempotencyKey, IdempotentFlow.ORDER)) {
            Order stored = orderRepository.findByIdempotencyKey(idempotencyKey).orElseThrow();
            if (!stored.matchesRequestHash(requestHash)) {
                throw new IdempotencyKeyReusedException(idempotencyKey);
            }
            return stored;
        }

        // Before any stock is touched: a concurrent request with this key waits here, or this one does.
        idempotencyKeys.claim(idempotencyKey, IdempotentFlow.ORDER);

        Order order = new Order(itemId, quantityRequested, idempotencyKey, requestHash);
        OrderAuditService.Snapshot before = orderAudit.snapshot(order);

        DecrementResult result = stockDecrementer().decrement(itemId, quantityRequested);
        if (!result.isDecremented()) {
            order.markFailed("Insufficient inventory: only " + result.available() + " available");
            Order failed = orderRepository.save(order);
            orderAudit.record(failed, before);
            afterCommit(() -> OrderEvents.rejected(OrderEvents.FLOW_DIRECT, failed));
            return failed;
        }

        // Save the order first so it has a generated orderId
        order.markAllocated();
        Order savedOrder = orderRepository.save(order);
        orderAudit.record(savedOrder, before);

        // Record the allocation against the saved order's id
        Allocation allocation = new Allocation(savedOrder.getOrderId(), itemId, quantityRequested, OrderStatus.ALLOCATED);
        allocationRepository.save(allocation);

        afterCommit(() -> OrderEvents.allocated(OrderEvents.FLOW_DIRECT, savedOrder));
        return savedOrder;
    }

    /** Business events are logged once the order is really stored: a rolled-back attempt (a retry, a lost race) logs nothing. */
    private static void afterCommit(Runnable log) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.run();
            }
        });
    }
}
