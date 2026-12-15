package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.service.OrderAllocationFacade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One run at a time: a second one while the first is in progress gets 409 Conflict (a state conflict, not a rate limit). */
@SpringBootTest(properties = "demo.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoRunBusyTest {

    private static final String BODY = "{\"stock\":10,\"orders\":1,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}";

    @Autowired
    private MockMvc mockMvc;
    @MockitoSpyBean
    private OrderAllocationFacade facade;

    @Test
    void aSecondRun_whileOneIsInProgress_is409_andTheFirstStillFinishes() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(call -> {
            inside.countDown();
            assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            return call.callRealMethod();
        }).when(facade).allocate(any(), any(), any());

        CompletableFuture<Integer> first = CompletableFuture.supplyAsync(() -> {
            try {
                return mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON).content(BODY))
                        .andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(inside.await(30, TimeUnit.SECONDS)).as("the first run reached the engine").isTrue();

        mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:demo-run-in-progress"))
                .andExpect(jsonPath("$.title").value("Run in progress"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value(containsString("already in progress")))
                .andExpect(jsonPath("$.message").value(containsString("already in progress")));

        release.countDown();
        assertThat(first.get(30, TimeUnit.SECONDS)).isEqualTo(200);

        // and the lock was released: a new run is accepted again
        mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
    }
}
