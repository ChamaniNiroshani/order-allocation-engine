package com.chamani.order_allocation_engine.consumer;

/** A message that can never be processed, however often it is delivered. */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }
}
