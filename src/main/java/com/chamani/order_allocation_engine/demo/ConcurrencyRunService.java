package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.concurrency.LockingMode;
import com.chamani.order_allocation_engine.exception.StockContentionException;
import com.chamani.order_allocation_engine.model.Order;
import com.chamani.order_allocation_engine.model.OrderStatus;
import com.chamani.order_allocation_engine.service.InventoryService;
import com.chamani.order_allocation_engine.service.OrderAllocationFacade;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fires many allocations at one new item from a small, bounded pool of threads, through the same
 * OrderAllocationFacade that POST /api/orders uses, and reports what happened. Only one run at a time: a second one
 * would compete for the same connections and the numbers would describe the wait, not the locking strategy.
 *
 * The pool is bounded on purpose (demo.concurrency-threads): at most that many requests are in flight at once, however
 * many orders the run fires. The orders beyond that wait in the pool's queue.
 */
@Service
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true")
public class ConcurrencyRunService {

    private static final Logger log = LoggerFactory.getLogger(ConcurrencyRunService.class);
    private static final long RUN_TIMEOUT_SECONDS = 60;

    private enum Outcome { ALLOCATED, REJECTED, CONTENTION, ERROR }

    private final OrderAllocationFacade facade;
    private final InventoryService inventory;
    private final JdbcTemplate jdbc;
    private final ExecutorService pool;
    private final AtomicBoolean running = new AtomicBoolean();

    public ConcurrencyRunService(OrderAllocationFacade facade, InventoryService inventory, JdbcTemplate jdbc,
                                 DemoProperties properties) {
        this.facade = facade;
        this.inventory = inventory;
        this.jdbc = jdbc;
        AtomicInteger threadNumber = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(properties.concurrencyThreads(), task -> {
            Thread thread = new Thread(task, "demo-run-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void stop() {
        pool.shutdownNow();
    }

    /** @throws DemoRunBusyException if another run is in progress */
    public ConcurrencyRunResponse run(ConcurrencyRunRequest request) {
        if (!running.compareAndSet(false, true)) {
            throw new DemoRunBusyException();
        }
        try {
            return doRun(request);
        } finally {
            running.set(false);
        }
    }

    private ConcurrencyRunResponse doRun(ConcurrencyRunRequest request) {
        UUID itemId = inventory.create(request.stock()).getItemId();

        List<Callable<Outcome>> orders = new ArrayList<>();
        for (int i = 0; i < request.orders(); i++) {
            orders.add(() -> fire(itemId, request.quantity(), request.lockingMode()));
        }

        long started = System.nanoTime();
        int[] counts = new int[Outcome.values().length];
        try {
            // Orders still unfinished after the timeout are cancelled and counted as errors.
            for (Future<Outcome> result : pool.invokeAll(orders, RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                counts[outcomeOf(result).ordinal()]++;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the concurrency run", e);
        }
        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        // The truth is in the database: the units recorded as allocated for this item, compared to what it started with.
        Integer allocatedUnits = jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity_allocated), 0) FROM allocation WHERE item_id = ?", Integer.class, itemId);
        int oversell = Math.max(0, allocatedUnits - request.stock());

        ConcurrencyRunResponse response = new ConcurrencyRunResponse(itemId, counts[Outcome.ALLOCATED.ordinal()],
                counts[Outcome.REJECTED.ordinal()], counts[Outcome.CONTENTION.ordinal()], counts[Outcome.ERROR.ordinal()],
                oversell, durationMs);
        log.info("Demo concurrency run: mode={} stock={} orders={} quantity={} allocated={} rejected={} contention={} errors={} oversell={} durationMs={}",
                request.lockingMode(), request.stock(), request.orders(), request.quantity(), response.allocated(),
                response.rejected(), response.contention(), response.errors(), response.oversell(), durationMs);
        return response;
    }

    /** One order, as a client would send it: its own idempotency key, the strategy this run asked for. */
    private Outcome fire(UUID itemId, int quantity, LockingMode mode) {
        try (DemoContext.Scope ignored = DemoContext.withLockingMode(mode)) {
            Order order = facade.allocate(itemId, quantity, UUID.randomUUID().toString());
            return order.getStatus() == OrderStatus.ALLOCATED ? Outcome.ALLOCATED : Outcome.REJECTED;
        } catch (StockContentionException e) {
            return Outcome.CONTENTION;      // the 503 the optimistic strategy gives after its last retry
        } catch (RuntimeException e) {
            log.debug("Demo order failed", e);
            return Outcome.ERROR;
        }
    }

    private static Outcome outcomeOf(Future<Outcome> result) {
        if (result.isCancelled()) {
            return Outcome.ERROR;
        }
        try {
            return result.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Outcome.ERROR;
        } catch (ExecutionException e) {
            return Outcome.ERROR;
        }
    }
}
