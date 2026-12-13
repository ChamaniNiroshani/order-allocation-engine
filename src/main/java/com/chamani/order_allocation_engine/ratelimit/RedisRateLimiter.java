package com.chamani.order_allocation_engine.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.Delay;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Token buckets kept in Redis (Bucket4j), so every instance of the application that uses the same Redis shares them.
 *
 * It connects on first use, not at startup: the application must start, and serve requests, without Redis. No call waits
 * longer than about the configured timeout, and while the connection is down commands are refused at once instead of
 * queueing up. Every failure is thrown to the caller, which decides what an unanswered limit means.
 */
public class RedisRateLimiter implements AutoCloseable {

    /** How long an idle bucket stays after it would be full again. A full bucket and a missing one behave the same. */
    private static final Duration KEEP_AFTER_REFILL = Duration.ofSeconds(10);

    static final String WARM_UP_KEY = "rl:warmup";
    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);

    private final Duration timeout;
    private final RedisURI uri;
    private final ClientResources resources;
    private final RedisClient client;
    private CompletableFuture<ProxyManager<String>> buckets;

    public RedisRateLimiter(RedisURI uri, Duration timeout) {
        this.uri = uri;
        this.uri.setTimeout(timeout);
        this.timeout = timeout;
        // reconnect every second: Lettuce's default backs off to 30 s, and until it reconnects nothing is limited
        this.resources = ClientResources.builder().reconnectDelay(Delay.constant(Duration.ofSeconds(1))).build();
        this.client = RedisClient.create(resources);
        this.client.setOptions(ClientOptions.builder()
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
                .build());
    }

    /**
     * Takes one token from the bucket {@code key}, creating a full bucket with this limit if there is none.
     *
     * @throws RateLimiterUnavailableException if Redis did not answer
     */
    public ConsumptionProbe tryConsume(String key, RateLimitProperties.Limit limit) {
        try {
            return buckets().get(timeout.toNanos(), TimeUnit.NANOSECONDS)
                    .builder()
                    .build(key, () -> configurationOf(limit))
                    .tryConsumeAndReturnRemaining(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RateLimiterUnavailableException(e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            throw new RateLimiterUnavailableException(e);
        }
    }

    /**
     * Connects and runs one command ahead of the first request. In a freshly started JVM that takes longer than the
     * timeout, so without this the first requests after a start would go through unlimited. Never throws: an unavailable
     * Redis must not stop the application from starting.
     */
    public void warmUp() {
        var once = new RateLimitProperties.Limit(1, Duration.ofHours(1));
        // the first try may run out of time while the connection is still being set up; the second finds it ready
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                tryConsume(WARM_UP_KEY, once);
                return;
            } catch (RateLimiterUnavailableException e) {
                log.debug("Rate limiter warm-up attempt {} got no answer", attempt, e);
            }
        }
    }

    /** One connection attempt at a time, shared by the requests that are waiting for it; a failed one is replaced. */
    private synchronized CompletableFuture<ProxyManager<String>> buckets() {
        if (buckets == null || buckets.isCompletedExceptionally()) {
            buckets = client.connectAsync(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE), uri)
                    .toCompletableFuture()
                    .thenApply(connection -> Bucket4jLettuce.casBasedBuilder(connection)
                            .expirationAfterWrite(ExpirationAfterWriteStrategy
                                    .basedOnTimeForRefillingBucketUpToMax(KEEP_AFTER_REFILL))
                            .requestTimeout(timeout)
                            .build());
        }
        return buckets;
    }

    private static BucketConfiguration configurationOf(RateLimitProperties.Limit limit) {
        return BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limit.requests())
                        .refillGreedy(limit.requests(), limit.period())
                        .build())
                .build();
    }

    @Override
    public void close() {
        client.shutdown(Duration.ZERO, Duration.ofSeconds(2));
        resources.shutdown(0, 2, TimeUnit.SECONDS);
    }
}
