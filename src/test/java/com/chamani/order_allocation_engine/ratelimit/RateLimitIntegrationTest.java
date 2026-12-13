package com.chamani.order_allocation_engine.ratelimit;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The limit as a client meets it, against a real Redis. Each test uses its own client address, so their buckets do not
 * mix. The periods are long, so that no token comes back while a test runs. /api/demo/ping does not exist: a 404 from it
 * is a request that got past the limiter, and it changes no data.
 */
@SpringBootTest(properties = {
        "rate-limit.enabled=true",
        "rate-limit.redis-timeout=5s",          // a slow test machine must not turn a decision into a bypass
        "rate-limit.demo-heavy.period=1h",     // the number of requests is the shipped default, 5
        "rate-limit.demo.requests=3", "rate-limit.demo.period=1h",
        "rate-limit.api.requests=5", "rate-limit.api.period=1h"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RateLimitIntegrationTest {

    private static final GenericContainer<?> REDIS = RedisContainers.create();

    static {
        REDIS.start();
    }

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", REDIS::getFirstMappedPort);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

    private static MockHttpServletRequestBuilder from(String ip, MockHttpServletRequestBuilder request) {
        return request.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }

    private ResultActions call(String ip, String path) throws Exception {
        return mockMvc.perform(from(ip, get(URI.create(path))));
    }

    private void use(int times, String ip, String path, int expectedStatus) throws Exception {
        for (int i = 0; i < times; i++) {
            call(ip, path).andExpect(status().is(expectedStatus));
        }
    }

    private double count(String policy, String outcome) {
        return meterRegistry.get(RateLimitMetrics.REQUESTS).tags("policy", policy, "outcome", outcome).counter().count();
    }

    @Test
    void theLimitIsAllowed_thenTheNextRequestIs429WithRetryAfterAndAProblemBody() throws Exception {
        double allowed = count("demo", "allowed");
        double rejected = count("demo", "rejected");

        for (int remaining = 2; remaining >= 0; remaining--) {
            call("192.0.2.1", "/api/demo/ping")
                    .andExpect(status().isNotFound())
                    .andExpect(header().string("X-RateLimit-Remaining", String.valueOf(remaining)));
        }

        mockMvc.perform(from("192.0.2.1", get("/api/demo/ping").header("X-Request-Id", "rate-limit-test-1")))
                .andExpect(status().isTooManyRequests())
                // 3 per hour is one token every 1200 s; a little of that has passed
                .andExpect(header().string("Retry-After", matchesPattern("1200|11\\d\\d")))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().string("X-Request-Id", "rate-limit-test-1"))
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:rate-limit-exceeded"))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.detail").value(matchesPattern("Too many requests\\. Try again in \\d+ s\\.")))
                .andExpect(jsonPath("$.policy").value("demo"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.timestamp").exists());

        assertThat(count("demo", "allowed") - allowed).isEqualTo(3);
        assertThat(count("demo", "rejected") - rejected).isEqualTo(1);
    }

    @Test
    void demoAndApiPoliciesHaveSeparateBuckets_andSoDoDifferentClients() throws Exception {
        use(3, "192.0.2.2", "/api/demo/ping", 404);
        use(1, "192.0.2.2", "/api/demo/ping", 429);

        use(5, "192.0.2.2", "/api/warehouses", 200);
        call("192.0.2.2", "/api/warehouses")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.policy").value("api"));

        use(1, "192.0.2.3", "/api/demo/ping", 404);
        use(1, "192.0.2.3", "/api/warehouses", 200);
    }

    /** The run is sent without a body: it is refused (not 429) after it got past the limiter, and nothing is fired. */
    @Test
    void concurrencyRunsAreLimitedAfterFive_whileOtherDemoCallsStillPass() throws Exception {
        double rejected = count("demo-heavy", "rejected");

        for (int remaining = 4; remaining >= 0; remaining--) {
            mockMvc.perform(from("192.0.2.7", post("/api/demo/concurrency-runs")))
                    .andExpect(status().is(not(429)))
                    .andExpect(header().string("X-RateLimit-Remaining", String.valueOf(remaining)));
        }
        mockMvc.perform(from("192.0.2.7", post("/api/demo/concurrency-runs")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.policy").value("demo-heavy"));
        mockMvc.perform(from("192.0.2.7", post(URI.create("/%61pi/demo/concurrency-runs"))))
                .andExpect(status().isTooManyRequests());

        use(3, "192.0.2.7", "/api/demo/ping", 404);
        assertThat(count("demo-heavy", "rejected") - rejected).isEqualTo(2);
    }

    /** The reset is cheap enough for the lighter policy: one warehouse comparison in the demo console makes four. */
    @Test
    void resetIsCountedAsALightDemoCall() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(from("192.0.2.8", post("/api/demo/reset"))).andExpect(status().is(not(429)));
        }
        mockMvc.perform(from("192.0.2.8", post("/api/demo/reset")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.policy").value("demo"));
    }

    @Test
    void anotherSpellingOfThePath_isCountedAsTheSamePath() throws Exception {
        use(3, "192.0.2.4", "/api/demo/ping", 404);

        use(1, "192.0.2.4", "/%61pi/demo/ping", 429);
        use(1, "192.0.2.4", "/api/%64emo/ping", 429);
        use(1, "192.0.2.4", "/api;x=1/demo/ping", 429);
    }

    @Test
    void idleBucketsExpire() throws Exception {
        use(1, "192.0.2.5", "/api/warehouses", 200);

        // one token of five per hour is missing, so the bucket is full again, and worthless, after about 12 minutes
        long ttlMillis = Long.parseLong(REDIS.execInContainer("redis-cli", "pttl", "rl:api:192.0.2.5").getStdout().trim());
        assertThat(ttlMillis).isBetween(1L, 730_000L);
    }

    /** Otherwise the first requests after a start would run out of time while connecting, and pass unlimited. */
    @Test
    void theConnectionIsWarmedUpAtStartup() throws Exception {
        assertThat(REDIS.execInContainer("redis-cli", "exists", RedisRateLimiter.WARM_UP_KEY).getStdout().trim())
                .isEqualTo("1");
    }

    @Test
    void actuatorHealthIsNeverLimited() throws Exception {
        use(5, "192.0.2.6", "/api/warehouses", 200);
        use(1, "192.0.2.6", "/api/warehouses", 429);

        for (int i = 0; i < 20; i++) {
            call("192.0.2.6", "/actuator/health")
                    .andExpect(status().isOk())
                    .andExpect(header().doesNotExist("X-RateLimit-Remaining"));
        }
    }
}
