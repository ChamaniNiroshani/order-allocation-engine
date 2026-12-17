package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.concurrency.OptimisticStockDecrementer;
import com.chamani.order_allocation_engine.concurrency.PessimisticStockDecrementer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The default (demo.enabled=false): the demo headers do nothing, and the demo filter does not exist. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoDisabledTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ApplicationContext context;
    @MockitoSpyBean
    private PessimisticStockDecrementer pessimistic;
    @MockitoSpyBean
    private OptimisticStockDecrementer optimistic;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void thereIsNoDemoFilter() {
        assertThat(context.getBeanNamesForType(DemoHeaderFilter.class)).isEmpty();
    }

    @Test
    void lockingModeHeader_isIgnored() throws Exception {
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantityAvailable\":5}")).andReturn().getResponse().getContentAsString();
        String item = objectMapper.readTree(body).get("itemId").asText();

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header(DemoHeaderFilter.LOCKING_MODE_HEADER, "OPTIMISTIC")
                        .content("{\"itemId\":\"" + item + "\",\"quantityRequested\":1}"))
                .andExpect(status().isCreated());

        verify(pessimistic).decrement(any(), anyInt());          // still the configured strategy
        verify(optimistic, never()).decrement(any(), anyInt());
    }

    @Test
    void anInvalidDemoHeader_isNotValidated_becauseNothingReadsIt() throws Exception {
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantityAvailable\":5}")).andReturn().getResponse().getContentAsString();
        String item = objectMapper.readTree(body).get("itemId").asText();

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header(DemoHeaderFilter.LOCKING_MODE_HEADER, "not-a-mode")
                        .content("{\"itemId\":\"" + item + "\",\"quantityRequested\":1}"))
                .andExpect(status().isCreated());
    }

    @Test
    void everyDemoEndpoint_is404_forEveryMethod() throws Exception {
        String run = "{\"stock\":100,\"orders\":10,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}";

        mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON).content(run))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/demo/concurrency-runs")).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/demo/concurrency-runs")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/demo/reset")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/demo/reset")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/demo/anything-else").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS", "POST", "PUT", "PATCH", "DELETE"})
    void everyHttpMethod_is404(String method) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), "/api/demo/reset")).andExpect(status().isNotFound());
    }

    @Test
    void paymentHeader_isIgnored_andTheCheckoutIsApproved() throws Exception {
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantityAvailable\":10}")).andReturn().getResponse().getContentAsString();
        String item = objectMapper.readTree(body).get("itemId").asText();

        mockMvc.perform(post("/api/checkout").contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header(DemoHeaderFilter.PAYMENT_HEADER, "decline")
                        .content("{\"itemId\":\"" + item + "\",\"quantityRequested\":4}"))
                .andExpect(status().isCreated());       // the configured gateway never fails, so a decline can only come from the header
    }
}
