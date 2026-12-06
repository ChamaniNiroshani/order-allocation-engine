package com.chamani.order_allocation_engine.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * demo.*: features that exist only so the demo console can show the engine working. Everything here is off by default and
 * switched on by the {@code demo} profile (application-demo.properties). With {@code demo.enabled=false} the demo endpoints
 * do not exist (404) and the demo headers are not read.
 *
 * @param enabled            master switch
 * @param concurrencyThreads how many requests one concurrency run fires at the same time. Keep it below the connection
 *                           pool size, or the run measures the wait for a connection and not the locking strategy.
 */
@ConfigurationProperties(prefix = "demo")
public record DemoProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("8") int concurrencyThreads) {

    public DemoProperties {
        if (concurrencyThreads < 1) {
            throw new IllegalArgumentException("demo.concurrency-threads must be at least 1, was " + concurrencyThreads);
        }
    }
}
