package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.concurrency.AtomicUpdateStockDecrementer;
import com.chamani.order_allocation_engine.concurrency.OptimisticStockDecrementer;
import com.chamani.order_allocation_engine.concurrency.PessimisticStockDecrementer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * X-Demo-Locking-Mode with demo.enabled=true: the request is allocated with the strategy it asks for. The configured
 * strategy (allocation.locking-mode, PESSIMISTIC by default) is observed through spies on the three decrementers.
 */
@SpringBootTest(properties = "demo.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoLockingModeTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoSpyBean
    private PessimisticStockDecrementer pessimistic;
    @MockitoSpyBean
    private OptimisticStockDecrementer optimistic;
    @MockitoSpyBean
    private AtomicUpdateStockDecrementer atomic;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String newItem(int stock) throws Exception {
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantityAvailable\":" + stock + "}"))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("itemId").asText();
    }

    private ResultActions order(String itemId, String modeHeader) throws Exception {
        var request = post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"itemId\":\"" + itemId + "\",\"quantityRequested\":1}");
        if (modeHeader != null) {
            request.header(DemoHeaderFilter.LOCKING_MODE_HEADER, modeHeader);
        }
        return mockMvc.perform(request);
    }

    @Test
    void optimisticHeader_allocatesWithTheOptimisticStrategy() throws Exception {
        order(newItem(5), "OPTIMISTIC").andExpect(status().isCreated());

        verify(optimistic).decrement(any(), anyInt());
        verify(pessimistic, never()).decrement(any(), anyInt());
        verify(atomic, never()).decrement(any(), anyInt());
    }

    @Test
    void atomicHeader_isAcceptedInAnyCase() throws Exception {
        order(newItem(5), "atomic_update").andExpect(status().isCreated());

        verify(atomic).decrement(any(), anyInt());
        verify(pessimistic, never()).decrement(any(), anyInt());
    }

    @Test
    void noHeader_usesTheConfiguredStrategy_evenAfterARequestThatChangedIt() throws Exception {
        String item = newItem(5);
        order(item, "OPTIMISTIC").andExpect(status().isCreated());
        order(item, null).andExpect(status().isCreated());     // same thread pool: nothing may leak from the first request

        verify(optimistic).decrement(any(), anyInt());
        verify(pessimistic).decrement(any(), anyInt());
    }

    @Test
    void unknownMode_is400_andNothingIsAllocated() throws Exception {
        String item = newItem(5);
        order(item, "OPTMISTIC")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-Demo-Locking-Mode must be one of [PESSIMISTIC, OPTIMISTIC, ATOMIC_UPDATE]"));

        verify(pessimistic, never()).decrement(any(), anyInt());
        verify(optimistic, never()).decrement(any(), anyInt());
    }
}
