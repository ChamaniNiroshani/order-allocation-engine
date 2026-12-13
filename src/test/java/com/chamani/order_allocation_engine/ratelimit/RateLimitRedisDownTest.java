package com.chamani.order_allocation_engine.ratelimit;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Nothing listens where Redis should be: the application starts, and requests pass unlimited (fail open). */
@SpringBootTest(properties = {
        "rate-limit.enabled=true",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1",
        "rate-limit.api.requests=1", "rate-limit.api.period=1h"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import(TestcontainersConfiguration.class)
class RateLimitRedisDownTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void requestsPass_areCountedAsBypassed_andAreWarnedAboutOnce(CapturedOutput output) throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/warehouses"))
                    .andExpect(status().isOk())
                    .andExpect(header().doesNotExist("X-RateLimit-Remaining"));
        }

        assertThat(meterRegistry.get(RateLimitMetrics.REQUESTS).tags("policy", "api", "outcome", "bypassed").counter().count())
                .isEqualTo(5);
        assertThat(output.getOut()).containsOnlyOnce("Rate limiter unavailable");
        // Redis is not part of the health check: an outage the limiter tolerates must not take the instance out
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
