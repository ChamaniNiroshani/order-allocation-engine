package com.chamani.order_allocation_engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/warehouses, GET /api/batches and GET /api/inventory. The database is shared with other tests, so each test looks only at what it created. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ListEndpointsTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String create(String url, String body) throws Exception {
        String response = mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id") != null
                ? objectMapper.readTree(response).get("id").asText()
                : objectMapper.readTree(response).get("itemId").asText();
    }

    private static List<String> texts(JsonNode array, String field) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.get(field).isNull() ? null : node.get(field).asText()));
        return values;
    }

    // ---- warehouses -------------------------------------------------------------------------------------------

    @Test
    void warehouses_areListedByName_withTheirCoordinates() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String zed = create("/api/warehouses", "{\"name\":\"zz-" + suffix + "\",\"lat\":6.9271,\"lon\":79.8612}");
        String alpha = create("/api/warehouses", "{\"name\":\"aa-" + suffix + "\",\"lat\":7.2906,\"lon\":80.6337}");

        JsonNode all = json("/api/warehouses");

        List<String> ids = texts(all, "id");
        assertThat(ids).contains(zed, alpha);
        assertThat(ids.indexOf(alpha)).isLessThan(ids.indexOf(zed));
        JsonNode first = all.get(ids.indexOf(alpha));
        assertThat(first.get("name").asText()).isEqualTo("aa-" + suffix);
        assertThat(first.get("lat").decimalValue()).isEqualByComparingTo("7.2906");
        assertThat(first.get("lon").decimalValue()).isEqualByComparingTo("80.6337");
    }

    // ---- batches ----------------------------------------------------------------------------------------------

    @Test
    void batches_ofOneSku_areListedEarliestExpiryFirst_andNeverExpiringStockLast() throws Exception {
        String sku = "LIST-" + UUID.randomUUID().toString().substring(0, 8);
        String warehouse = create("/api/warehouses", "{\"name\":\"w-" + sku + "\",\"lat\":6.9,\"lon\":79.8}");
        String never = create("/api/batches", "{\"sku\":\"" + sku + "\",\"warehouseId\":\"" + warehouse + "\",\"qtyAvailable\":5}");
        String late = create("/api/batches", "{\"sku\":\"" + sku + "\",\"warehouseId\":\"" + warehouse + "\",\"qtyAvailable\":6,\"expiryDate\":\"2031-06-30\"}");
        String soon = create("/api/batches", "{\"sku\":\"" + sku + "\",\"warehouseId\":\"" + warehouse + "\",\"qtyAvailable\":7,\"expiryDate\":\"2031-01-15\"}");

        JsonNode batches = json("/api/batches?sku=" + sku);

        assertThat(texts(batches, "id")).containsExactly(soon, late, never);
        assertThat(texts(batches, "expiryDate")).containsExactly("2031-01-15", "2031-06-30", null);
        assertThat(batches.get(0).get("sku").asText()).isEqualTo(sku);
        assertThat(batches.get(0).get("warehouseId").asText()).isEqualTo(warehouse);
        assertThat(batches.get(0).get("qtyAvailable").asInt()).isEqualTo(7);
        assertThat(batches.get(0).get("qtyReserved").asInt()).isZero();
    }

    @Test
    void batches_ofAnUnknownSku_areAnEmptyList() throws Exception {
        assertThat(json("/api/batches?sku=NO-SUCH-" + UUID.randomUUID())).isEmpty();
    }

    @Test
    void batches_withoutASku_includeEveryBatch() throws Exception {
        String sku = "ALL-" + UUID.randomUUID().toString().substring(0, 8);
        String warehouse = create("/api/warehouses", "{\"name\":\"w-" + sku + "\",\"lat\":6.9,\"lon\":79.8}");
        String batch = create("/api/batches", "{\"sku\":\"" + sku + "\",\"warehouseId\":\"" + warehouse + "\",\"qtyAvailable\":1}");

        assertThat(texts(json("/api/batches"), "id")).contains(batch);
        assertThat(texts(json("/api/batches?sku="), "id")).contains(batch);    // a blank filter is no filter
    }

    // ---- inventory --------------------------------------------------------------------------------------------

    @Test
    void inventory_isNewestFirst_andPaged() throws Exception {
        List<String> created = new ArrayList<>();
        for (int stock = 1; stock <= 3; stock++) {
            created.add(create("/api/inventory", "{\"quantityAvailable\":" + stock + "}"));
            Thread.sleep(5);                                   // distinct creation times
        }

        JsonNode firstPage = json("/api/inventory?page=0&size=2");
        assertThat(texts(firstPage.get("items"), "itemId")).containsExactly(created.get(2), created.get(1));
        assertThat(firstPage.get("page").asInt()).isZero();
        assertThat(firstPage.get("size").asInt()).isEqualTo(2);
        assertThat(firstPage.get("totalItems").asLong()).isGreaterThanOrEqualTo(3);
        assertThat(firstPage.get("totalPages").asInt()).isGreaterThanOrEqualTo(2);

        JsonNode secondPage = json("/api/inventory?page=1&size=2");
        assertThat(secondPage.get("items").get(0).get("itemId").asText()).isNotIn(created.get(2), created.get(1));
        assertThat(firstPage.get("items").get(0).get("quantityAvailable").asInt()).isEqualTo(3);
        assertThat(firstPage.get("items").get(0).get("quantityReserved").asInt()).isZero();
    }

    @Test
    void inventory_hasAPageSizeOf20_whenNoneIsGiven() throws Exception {
        JsonNode page = json("/api/inventory");

        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("items").size()).isLessThanOrEqualTo(20);
    }

    @Test
    void inventory_pageParametersOutOfRange_are400() throws Exception {
        mockMvc.perform(get("/api/inventory?size=0")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("size must be at least 1"));
        mockMvc.perform(get("/api/inventory?size=101")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("size must be at most 100"));
        mockMvc.perform(get("/api/inventory?page=-1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("page must not be negative"));
        mockMvc.perform(get("/api/inventory?page=abc")).andExpect(status().isBadRequest());
    }

    @Test
    void inventory_aPageBeyondTheEnd_isEmpty_notAnError() throws Exception {
        assertThat(json("/api/inventory?page=100000&size=100").get("items")).isEmpty();
    }
}
