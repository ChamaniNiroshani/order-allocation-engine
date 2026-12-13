package com.chamani.order_allocation_engine.ratelimit;

/** Redis did not answer, so it is not known whether the request is within its limit. */
public class RateLimiterUnavailableException extends RuntimeException {

    public RateLimiterUnavailableException(Throwable cause) {
        super(cause);
    }
}
