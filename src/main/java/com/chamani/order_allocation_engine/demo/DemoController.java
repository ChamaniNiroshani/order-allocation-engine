package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for the demo console. They exist only with demo.enabled=true; without it every /api/demo path is a 404. */
@Tag(name = OpenApiConfig.TAG_DEMO)
@RestController
@RequestMapping("/api/demo")
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true")
public class DemoController {

    private final ConcurrencyRunService concurrencyRuns;
    private final DemoDataService demoData;

    public DemoController(ConcurrencyRunService concurrencyRuns, DemoDataService demoData) {
        this.concurrencyRuns = concurrencyRuns;
        this.demoData = demoData;
    }

    @Operation(summary = "Fire many orders at one new item from the server and report the outcome",
            description = "Creates an item with the given stock and sends the orders from a small, bounded pool of server "
                    + "threads, so the requests really overlap (a browser cannot do that: it opens about 6 connections per host "
                    + "over HTTP/1.1). Blocks until the run is done. One run at a time. Demo profile only.")
    @ApiResponse(responseCode = "200", description = "The run finished",
            content = @Content(schema = @Schema(implementation = ConcurrencyRunResponse.class)))
    @ApiResponse(responseCode = "400", ref = OpenApiConfig.BAD_REQUEST)
    @ApiResponse(responseCode = "415", ref = OpenApiConfig.UNSUPPORTED_MEDIA_TYPE)
    @ApiResponse(responseCode = "409", description = "Another run is in progress (problem+json). Start this one when it has finished",
            content = @Content(mediaType = "application/problem+json"))
    @ApiResponse(responseCode = "503", ref = OpenApiConfig.UNAVAILABLE)
    @PostMapping(path = "/concurrency-runs", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ConcurrencyRunResponse concurrencyRun(@Valid @RequestBody ConcurrencyRunRequest request) {
        return concurrencyRuns.run(request);
    }

    @Operation(summary = "Put the demo warehouses and batches back to the seed",
            description = "Deletes every warehouse, batch and fulfilment order and loads the dev seed again, with expiry dates "
                    + "counted from today. Inventory items and direct or checkout orders are not touched. Demo profile only.")
    @ApiResponse(responseCode = "200", description = "The data is back to the seed",
            content = @Content(schema = @Schema(implementation = DemoResetResponse.class)))
    @ApiResponse(responseCode = "503", ref = OpenApiConfig.UNAVAILABLE)
    @PostMapping(path = "/reset", produces = MediaType.APPLICATION_JSON_VALUE)
    public DemoResetResponse reset() {
        return demoData.reset();
    }
}
