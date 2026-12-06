package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.TestcontainersConfiguration;
import com.chamani.order_allocation_engine.concurrency.LockingMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/demo/concurrency-runs against a real PostgreSQL: the engine's promise, measured from the server side. */
@SpringBootTest(properties = "demo.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoConcurrencyRunTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode run(int stock, int orders, int quantity, String mode) throws Exception {
        String body = mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stock\":" + stock + ",\"orders\":" + orders + ",\"quantity\":" + quantity
                                + ",\"lockingMode\":\"" + mode + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    @ParameterizedTest
    @EnumSource(LockingMode.class)
    void twiceTheStock_neverOversells_inEveryStrategy(LockingMode mode) throws Exception {
        JsonNode result = run(100, 200, 1, mode.name());

        int allocated = result.get("allocated").asInt();
        int rejected = result.get("rejected").asInt();
        int contention = result.get("contention").asInt();
        assertThat(allocated + rejected + contention + result.get("errors").asInt()).isEqualTo(200);
        assertThat(result.get("oversell").asInt()).isZero();
        assertThat(result.get("errors").asInt()).isZero();
        assertThat(allocated).isLessThanOrEqualTo(100);
        assertThat(result.get("durationMs").asLong()).isPositive();

        if (mode != LockingMode.OPTIMISTIC) {
            // queueing on a row lock, or one conditional UPDATE: nothing ever gives up. (The optimistic strategy may give up
            // with a 503 after its last retry: that is counted as contention, so its split is not fixed.)
            assertThat(contention).isZero();
            assertThat(allocated).isEqualTo(100);
            assertThat(rejected).isEqualTo(100);
        }

        // the stock the item really has left agrees with the allocations
        mockMvc.perform(get("/api/inventory/" + result.get("itemId").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantityAvailable").value(100 - allocated));
    }

    @Test
    void quantityPerOrder_isInUnits() throws Exception {
        JsonNode result = run(100, 30, 10, "PESSIMISTIC");

        assertThat(result.get("allocated").asInt()).isEqualTo(10);   // 10 orders of 10 units use all 100
        assertThat(result.get("rejected").asInt()).isEqualTo(20);
        assertThat(result.get("oversell").asInt()).isZero();
    }

    @Test
    void stockThatCoversEveryOrder_allocatesAll() throws Exception {
        JsonNode result = run(500, 50, 1, "ATOMIC_UPDATE");

        assertThat(result.get("allocated").asInt()).isEqualTo(50);
        assertThat(result.get("rejected").asInt()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"stock\":100,\"orders\":501,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}",
            "{\"stock\":100,\"orders\":0,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}",
            "{\"stock\":-1,\"orders\":10,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}",
            "{\"stock\":100,\"orders\":10,\"quantity\":0,\"lockingMode\":\"PESSIMISTIC\"}",
            "{\"stock\":100,\"orders\":10,\"quantity\":1}",
            "{\"stock\":100,\"orders\":10,\"quantity\":1,\"lockingMode\":\"SPEEDY\"}",
            "{\"orders\":10,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}",
            "not json"})
    void invalidRequests_are400(String body) throws Exception {
        mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tooManyOrders_saysTheLimit() throws Exception {
        mockMvc.perform(post("/api/demo/concurrency-runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stock\":100,\"orders\":501,\"quantity\":1,\"lockingMode\":\"PESSIMISTIC\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("orders must be at most 500"));
    }
}
