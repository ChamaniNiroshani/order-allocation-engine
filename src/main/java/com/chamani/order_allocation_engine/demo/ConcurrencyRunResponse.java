package com.chamani.order_allocation_engine.demo;

import java.util.UUID;

/**
 * What one run did. allocated, rejected, contention and errors count requests and add up to the orders fired.
 * oversell is in UNITS and is read from the allocation rows in the database, not from the responses: how much was
 * allocated beyond the starting stock. A correct engine always reports 0.
 */
public record ConcurrencyRunResponse(UUID itemId, int allocated, int rejected, int contention, int errors, int oversell,
                                     long durationMs) {
}
