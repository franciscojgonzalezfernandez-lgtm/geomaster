package com.geomaster.core.budget;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Operator backoffice (FR-OPS-01, budget-guard-backoffice REQ-11, REQ-13). */
@RestController
@RequestMapping("/v1/ops")
public class OpsController {

    private final OpsCostsService service;

    public OpsController(OpsCostsService service) {
        this.service = service;
    }

    @Operation(operationId = "getOpsCosts", summary = "The month's provider costs, forecast and top spenders (operators only)")
    @ApiResponse(responseCode = "200", description = "Costs of the month (to = now for the current month)")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The token has no ops scope", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "month is not YYYY-MM or is in the future", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/costs")
    public OpsCosts costs(@Parameter(description = "UTC month as YYYY-MM; defaults to the current month")
                          @RequestParam(required = false) String month) {
        return service.costs(month);
    }
}
