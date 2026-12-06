package com.chamani.order_allocation_engine.fulfilment;

import com.chamani.order_allocation_engine.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** POST and GET /api/batches: set-up and read endpoints for the multi-warehouse flow (docs/adr/0004). */
@Tag(name = OpenApiConfig.TAG_FULFILMENT)
@RestController
@RequestMapping("/api/batches")
public class BatchController {

    private final WarehouseCatalogService catalog;

    public BatchController(WarehouseCatalogService catalog) {
        this.catalog = catalog;
    }

    @Operation(summary = "List stock batches, earliest expiry first, optionally for one SKU")
    @ApiResponse(responseCode = "200", description = "The batches. An unknown SKU gives an empty list")
    @ApiResponse(responseCode = "503", ref = OpenApiConfig.UNAVAILABLE)
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public java.util.List<FulfilmentDtos.BatchResponse> list(@RequestParam(required = false) String sku) {
        return catalog.listBatches(sku).stream().map(FulfilmentDtos.BatchResponse::from).toList();
    }

    @Operation(summary = "Create a stock batch in a warehouse")
    @ApiResponse(responseCode = "201", description = "Batch created",
            content = @Content(schema = @Schema(implementation = FulfilmentDtos.BatchResponse.class)))
    @ApiResponse(responseCode = "400", ref = OpenApiConfig.BAD_REQUEST)
    @ApiResponse(responseCode = "415", ref = OpenApiConfig.UNSUPPORTED_MEDIA_TYPE)
    @ApiResponse(responseCode = "404", ref = OpenApiConfig.NOT_FOUND)
    @ApiResponse(responseCode = "503", ref = OpenApiConfig.UNAVAILABLE)
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FulfilmentDtos.BatchResponse> create(@Valid @RequestBody FulfilmentDtos.CreateBatchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(FulfilmentDtos.BatchResponse.from(catalog.createBatch(request)));
    }
}
