package com.chamani.order_allocation_engine.demo;

/** A concurrency run is already in progress: runs share one small pool and one connection pool, so they take turns (HTTP 409). */
public class DemoRunBusyException extends RuntimeException {

    public DemoRunBusyException() {
        super("A concurrency run is already in progress. Wait until it has finished, then start the next one.");
    }
}
