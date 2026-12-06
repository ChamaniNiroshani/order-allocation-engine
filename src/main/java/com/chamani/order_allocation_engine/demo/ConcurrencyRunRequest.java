package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.concurrency.LockingMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The body of POST /api/demo/concurrency-runs. */
public record ConcurrencyRunRequest(
        @NotNull(message = "stock is required")
        @Min(value = 0, message = "stock must not be negative")
        @Max(value = ConcurrencyRunRequest.MAX_STOCK, message = "stock must be at most " + ConcurrencyRunRequest.MAX_STOCK)
        Integer stock,

        @NotNull(message = "orders is required")
        @Min(value = 1, message = "orders must be at least 1")
        @Max(value = ConcurrencyRunRequest.MAX_ORDERS, message = "orders must be at most " + ConcurrencyRunRequest.MAX_ORDERS)
        Integer orders,

        @NotNull(message = "quantity is required")
        @Min(value = 1, message = "quantity must be at least 1")
        @Max(value = ConcurrencyRunRequest.MAX_QUANTITY, message = "quantity must be at most " + ConcurrencyRunRequest.MAX_QUANTITY)
        Integer quantity,

        @NotNull(message = "lockingMode is required")
        LockingMode lockingMode) {

    public static final int MAX_STOCK = 100_000;
    public static final int MAX_ORDERS = 500;
    public static final int MAX_QUANTITY = 1_000;
}
