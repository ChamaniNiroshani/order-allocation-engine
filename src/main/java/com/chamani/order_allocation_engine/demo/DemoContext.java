package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.concurrency.LockingMode;

import java.util.Optional;

/**
 * Per-request overrides for the demo console, carried on the thread that handles the request. Nothing sets them unless
 * {@code demo.enabled=true} (the filter and the demo endpoints are the only writers), so with demo off every lookup is empty
 * and the engine behaves exactly as configured.
 *
 * A thread-local does not follow work handed to another thread: whoever hands work over must read the value first and
 * set it again inside the other thread.
 */
public final class DemoContext {

    private static final ThreadLocal<LockingMode> LOCKING_MODE = new ThreadLocal<>();
    private static final ThreadLocal<DemoPayment> PAYMENT = new ThreadLocal<>();

    private DemoContext() {}

    /** The locking mode asked for on this request, if any. */
    public static Optional<LockingMode> lockingMode() {
        return Optional.ofNullable(LOCKING_MODE.get());
    }

    /** The payment outcome asked for on this request, if any. */
    public static Optional<DemoPayment> payment() {
        return Optional.ofNullable(PAYMENT.get());
    }

    /** Uses {@code outcome} on this thread until the returned scope is closed. A null outcome changes nothing. */
    public static Scope withPayment(DemoPayment outcome) {
        DemoPayment previous = PAYMENT.get();
        if (outcome != null) {
            PAYMENT.set(outcome);
        }
        return () -> {
            if (previous == null) {
                PAYMENT.remove();
            } else {
                PAYMENT.set(previous);
            }
        };
    }

    /** Uses {@code mode} on this thread until the returned scope is closed. A null mode changes nothing. */
    public static Scope withLockingMode(LockingMode mode) {
        LockingMode previous = LOCKING_MODE.get();
        if (mode != null) {
            LOCKING_MODE.set(mode);
        }
        return () -> {
            if (previous == null) {
                LOCKING_MODE.remove();
            } else {
                LOCKING_MODE.set(previous);
            }
        };
    }

    /** Ends an override. Does not throw, so it can be used in try-with-resources without a catch. */
    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
