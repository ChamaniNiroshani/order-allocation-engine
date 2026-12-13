package com.chamani.order_allocation_engine.ratelimit;

import io.lettuce.core.RedisURI;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisRateLimiterTest {

    private static final GenericContainer<?> REDIS = RedisContainers.create();
    private static final RateLimitProperties.Limit TEN_PER_HOUR = new RateLimitProperties.Limit(10, Duration.ofHours(1));

    @BeforeAll
    static void start() {
        REDIS.start();
    }

    @AfterAll
    static void stop() {
        REDIS.stop();
    }

    /**
     * Why the buckets are in Redis: two limiters (two application instances) share ONE limit. Kept in each instance's
     * memory, the same limit would allow 10 requests per instance.
     */
    @Test
    void twoInstancesOnOneRedis_enforceOneCombinedLimit() throws Exception {
        try (RedisRateLimiter first = new RedisRateLimiter(RedisContainers.uri(REDIS), Duration.ofSeconds(5));
             RedisRateLimiter second = new RedisRateLimiter(RedisContainers.uri(REDIS), Duration.ofSeconds(5));
             ExecutorService threads = Executors.newFixedThreadPool(8)) {
            List<Callable<Boolean>> requests = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                RedisRateLimiter instance = i % 2 == 0 ? first : second;
                requests.add(() -> instance.tryConsume("rl:api:shared", TEN_PER_HOUR).isConsumed());
            }

            int allowed = 0;
            for (Future<Boolean> answer : threads.invokeAll(requests)) {
                allowed += answer.get() ? 1 : 0;
            }

            assertThat(allowed).isEqualTo(10);
        }
    }

    /** A Redis that accepts the connection but never answers must not hang the request; when it is back, so is the limit. */
    @Test
    void aFrozenRedis_failsWithinTheTimeout_andWorksAgainAfterwards() {
        RedisURI uri = RedisContainers.uri(REDIS);
        try (RedisRateLimiter limiter = new RedisRateLimiter(uri, Duration.ofSeconds(1))) {
            assertThat(limiter.tryConsume("rl:api:frozen", TEN_PER_HOUR).getRemainingTokens()).isEqualTo(9);

            REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
            try {
                long start = System.nanoTime();
                assertThatThrownBy(() -> limiter.tryConsume("rl:api:frozen", TEN_PER_HOUR))
                        .isInstanceOf(RateLimiterUnavailableException.class);
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
            } finally {
                REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
            }

            // the frozen call may or may not have taken a token once Redis resumed
            assertThat(limiter.tryConsume("rl:api:frozen", TEN_PER_HOUR).getRemainingTokens()).isBetween(7L, 8L);
        }
    }
}
