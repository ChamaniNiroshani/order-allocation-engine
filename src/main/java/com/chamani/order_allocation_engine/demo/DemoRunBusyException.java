package com.chamani.order_allocation_engine.demo;

/** A concurrency run is already in progress: runs share one small pool and one connection pool, so they take turns (HTTP 429). */
public class DemoRunBusyException extends RuntimeException {

    private final int retryAfterSeconds;

    public DemoRunBusyException(int retryAfterSeconds) {
        super("A concurrency run is already in progress. Try again in a moment.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public int getRetryAfterSeconds() { return retryAfterSeconds; }
}
