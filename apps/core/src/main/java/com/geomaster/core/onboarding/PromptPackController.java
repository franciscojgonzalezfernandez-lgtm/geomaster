package com.geomaster.core.onboarding;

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
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Background prompt packs: suggest, store and analyse in one click (onboarding-agent REQ-24..REQ-27). */
@RestController
public class PromptPackController {

    /**
     * {@code status}: running, done or failed. {@code error}: null, prompts_limit, suggestions_unavailable,
     * interrupted, error, or scan_&lt;reason&gt; (the scans API's 409 reasons).
     */
    public record PromptPackResponse(UUID id, String status, int promptsCreated, UUID scanId, String error,
                                     OffsetDateTime createdAt, OffsetDateTime finishedAt) {
        static PromptPackResponse of(PromptPackRepository.Run r) {
            return new PromptPackResponse(r.id(), r.status(), r.promptsCreated(), r.scanId(), r.error(), r.createdAt(), r.finishedAt());
        }
    }

    /** {@code pack} is null when the project never ran one. */
    public record LatestPromptPackResponse(PromptPackResponse pack) {}

    private final PromptPackService service;

    public PromptPackController(PromptPackService service) {
        this.service = service;
    }

    @Operation(operationId = "startPromptPack", summary = "Suggest prompts for the free plan slots, store them and start a scan, in the background; returns the running pack (the same one if a pack is already running)")
    @ApiResponse(responseCode = "202", description = "Pack running")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/v1/projects/{projectId}/prompt-pack")
    public ResponseEntity<PromptPackResponse> start(@PathVariable UUID projectId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(PromptPackResponse.of(service.start(projectId)));
    }

    @Operation(operationId = "getPromptPack", summary = "The project's latest prompt pack and its progress")
    @ApiResponse(responseCode = "200", description = "Latest pack (null when none)")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/prompt-pack")
    public LatestPromptPackResponse latest(@PathVariable UUID projectId) {
        return new LatestPromptPackResponse(service.latest(projectId).map(PromptPackResponse::of).orElse(null));
    }
}
