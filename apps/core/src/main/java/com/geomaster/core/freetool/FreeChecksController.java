package com.geomaster.core.freetool;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * The anonymous check (free-tool T4). Reached only with a token of scope {@code free_tool}, which web mints
 * after it has verified the Turnstile token (REQ-4); such a token opens nothing else.
 */
@RestController
@RequestMapping("/v1/free-checks")
public class FreeChecksController {

    private final FreeCheckService service;

    public FreeChecksController(FreeCheckService service) {
        this.service = service;
    }

    @Schema(name = "StartFreeCheck", requiredProperties = {"domain", "engine", "locale", "country", "clientKey"})
    public record StartRequest(
            String domain,
            @Schema(allowableValues = {"openai", "gemini", "claude"}) String engine,
            @Schema(allowableValues = {"en", "de", "fr", "es"}) String locale,
            @Schema(allowableValues = {"CH", "DE", "AT", "ES"}) String country,
            @Schema(description = "Keyed SHA-256 (hex) of the visitor's IP; never the address itself") String clientKey) {}

    @Schema(name = "StartedFreeCheck")
    public record StartedResponse(UUID id) {}

    @Operation(operationId = "startFreeCheck", summary = "Start an anonymous check, or return the one of the last 24 hours")
    @ApiResponse(responseCode = "200", description = "The same check was made in the last 24 hours: nothing was started")
    @ApiResponse(responseCode = "201", description = "Check started", content = @Content(mediaType = "application/json", schema = @Schema(implementation = StartedResponse.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token, or one without the free_tool scope", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Not available now; reason is free_tool_paused or free_tool_disabled", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Invalid domain, engine, language or country", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "429", description = "A cap of the last 24 hours was reached; reason is client_limit, domain_limit or daily_limit", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<StartedResponse> start(@RequestBody StartRequest body) {
        FreeCheckService.Started s = service.start(body.domain(), body.engine(), body.locale(), body.country(), body.clientKey());
        return ResponseEntity.status(s.created() ? HttpStatus.CREATED : HttpStatus.OK).body(new StartedResponse(s.id()));
    }

    @Operation(operationId = "getFreeCheck", summary = "An anonymous check: its progress, then its result")
    @ApiResponse(responseCode = "200", description = "The check; one still open after the time limit reads as failed")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token, or one without the free_tool scope", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such check, or deleted after 90 days", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public FreeCheckView get(@PathVariable UUID id) {
        return service.get(id);
    }
}
