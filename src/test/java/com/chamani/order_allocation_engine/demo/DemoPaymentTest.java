package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/checkout with X-Demo-Payment, through the whole saga. The charge runs on another thread than the request, so
 * these also prove the header reaches the gateway. The fake gateway is configured NEVER to fail or time out here: every
 * decline and timeout below comes from the header alone.
 */
@SpringBootTest(properties = {"demo.enabled=true", "payment.fake.failure-rate=0.0", "payment.fake.timeout-rate=0.0",
        "payment.fake.latency-ms=0", "payment.fake.timeout-ms=50"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoPaymentTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String newItem(int stock) throws Exception {
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantityAvailable\":" + stock + "}")).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("itemId").asText();
    }

    private ResultActions checkout(String item, String key, String payment) throws Exception {
        var request = post("/api/checkout").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .content("{\"itemId\":\"" + item + "\",\"quantityRequested\":4}");
        if (payment != null) {
            request.header(DemoHeaderFilter.PAYMENT_HEADER, payment);
        }
        return mockMvc.perform(request);
    }

    private void assertStock(String item, int available, int reserved) throws Exception {
        mockMvc.perform(get("/api/inventory/" + item))
                .andExpect(jsonPath("$.quantityAvailable").value(available))
                .andExpect(jsonPath("$.quantityReserved").value(reserved));
    }

    @Test
    void decline_is402_theOrderIsCancelled_andTheStockComesBack() throws Exception {
        String item = newItem(10);

        checkout(item, UUID.randomUUID().toString(), "decline")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertStock(item, 10, 0);
    }

    @Test
    void timeout_is502_theOrderIsCancelled_andTheStockComesBack() throws Exception {
        String item = newItem(10);

        checkout(item, UUID.randomUUID().toString(), "timeout")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertStock(item, 10, 0);
    }

    @Test
    void approve_is201_andTheUnitsLeaveTheWarehouse() throws Exception {
        String item = newItem(10);

        checkout(item, UUID.randomUUID().toString(), "approve")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertStock(item, 6, 0);
    }

    @Test
    void noHeader_followsTheConfiguredGateway() throws Exception {
        checkout(newItem(10), UUID.randomUUID().toString(), null).andExpect(status().isCreated());
    }

    @Test
    void aRetryOfTheSameKey_returnsTheSameOrder_whateverThePaymentHeaderSays() throws Exception {
        String item = newItem(10);
        String key = UUID.randomUUID().toString();

        String first = checkout(item, key, "decline").andExpect(status().isPaymentRequired())
                .andReturn().getResponse().getContentAsString();
        String retry = checkout(item, key, "approve").andExpect(status().isPaymentRequired())
                .andReturn().getResponse().getContentAsString();

        JsonNode firstOrder = objectMapper.readTree(first);
        JsonNode retryOrder = objectMapper.readTree(retry);
        org.assertj.core.api.Assertions.assertThat(retryOrder.get("orderId")).isEqualTo(firstOrder.get("orderId"));
        assertStock(item, 10, 0);
    }

    @Test
    void unknownOutcome_is400() throws Exception {
        checkout(newItem(10), UUID.randomUUID().toString(), "maybe")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("X-Demo-Payment must be one of [APPROVE, DECLINE, TIMEOUT]"));
    }
}
