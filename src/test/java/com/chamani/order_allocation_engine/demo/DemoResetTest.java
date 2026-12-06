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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/demo/reset: the seed warehouses and batches come back, and what a demo run did to them is gone. */
@SpringBootTest(properties = "demo.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoResetTest {

    private static final String COLOMBO = "00000000-0000-0000-0000-0000000000c1";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void reset() throws Exception {
        mockMvc.perform(post("/api/demo/reset")).andExpect(status().isOk())
                .andExpect(jsonPath("$.warehouses").value(3))
                .andExpect(jsonPath("$.batches").value(7));
    }

    private int totalAvailable(String sku) throws Exception {
        int sum = 0;
        for (JsonNode batch : json("/api/batches?sku=" + sku)) {
            sum += batch.get("qtyAvailable").asInt();
        }
        return sum;
    }

    private String fulfil(String key) throws Exception {
        return mockMvc.perform(post("/api/fulfilments").contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", key)
                        .content("{\"sku\":\"MILK-1L\",\"quantity\":10,\"deliveryLat\":6.93,\"deliveryLon\":79.86,\"customerTier\":\"PRIORITY\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void reset_loadsTheSeedWarehousesAndBatches() throws Exception {
        reset();

        JsonNode warehouses = json("/api/warehouses");
        assertThat(warehouses).hasSize(3);
        assertThat(warehouses.get(0).get("name").asText()).isEqualTo("Colombo");   // by name
        assertThat(warehouses.get(0).get("id").asText()).isEqualTo(COLOMBO);

        assertThat(json("/api/batches")).hasSize(7);
        assertThat(totalAvailable("MILK-1L")).isEqualTo(15 + 25 + 100 + 30 + 500);
        assertThat(totalAvailable("RICE-5KG")).isEqualTo(100);
        // dates are counted from today: the first MILK-1L batch (not expired) has some days of shelf life left
        assertThat(LocalDate.parse(json("/api/batches?sku=MILK-1L").get(1).get("expiryDate").asText())).isAfter(LocalDate.now().minusDays(1));
    }

    @Test
    void reset_undoesWhatADemoRunDidToTheStock_andWhatWasAddedAround_it() throws Exception {
        reset();
        String key = UUID.randomUUID().toString();
        String fulfilmentId = objectMapper.readTree(fulfil(key)).get("id").asText();
        assertThat(totalAvailable("MILK-1L")).isEqualTo(670 - 10);                  // the order took 10 units
        mockMvc.perform(post("/api/warehouses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Jaffna\",\"lat\":9.66,\"lon\":80.01}")).andExpect(status().isCreated());
        assertThat(json("/api/warehouses")).hasSize(4);

        reset();

        assertThat(totalAvailable("MILK-1L")).isEqualTo(670);
        assertThat(json("/api/warehouses")).hasSize(3);
        mockMvc.perform(get("/api/fulfilments/" + fulfilmentId)).andExpect(status().isNotFound());
        // the old key is free again: it is a new order, not a replay of one that no longer exists
        fulfil(key);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_key WHERE idempotency_key = ?", Integer.class, key)).isEqualTo(1);
    }

    @Test
    void reset_twiceInARow_changesNothing() throws Exception {
        reset();
        reset();

        assertThat(json("/api/warehouses")).hasSize(3);
        assertThat(json("/api/batches")).hasSize(7);
    }

    @Test
    void reset_leavesInventoryItemsAndOrdersAlone() throws Exception {
        reset();
        String body = mockMvc.perform(post("/api/inventory").contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantityAvailable\":42}")).andReturn().getResponse().getContentAsString();
        String item = objectMapper.readTree(body).get("itemId").asText();

        reset();

        mockMvc.perform(get("/api/inventory/" + item)).andExpect(status().isOk()).andExpect(jsonPath("$.quantityAvailable").value(42));
    }
}
