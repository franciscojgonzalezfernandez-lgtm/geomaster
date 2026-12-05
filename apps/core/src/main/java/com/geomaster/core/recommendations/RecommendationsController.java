package com.geomaster.core.recommendations;

import com.geomaster.core.recommendations.RecommendationViews.RecommendationDetail;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationList;
import com.geomaster.core.recommendations.RecommendationViews.RecommendationStatusChange;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Recommendations of a project (recommendations REQ-17, REQ-20, REQ-21), account-scoped. */
@RestController
public class RecommendationsController {

    private final RecommendationService service;

    public RecommendationsController(RecommendationService service) {
        this.service = service;
    }

    @Operation(operationId = "listRecommendations",
            summary = "The project's recommendations by priority, capped by the plan; dismissed ones only with status=dismissed")
    @ApiResponse(responseCode = "200", description = "List; hiddenByPlan counts open or in-progress items beyond the plan's cap")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown status, type, locale or engine", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/recommendations")
    public RecommendationList list(
            @PathVariable UUID projectId,
            @Parameter(schema = @Schema(allowableValues = {"open", "in_progress", "done", "verified", "no_impact", "dismissed"}))
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(description = "Interface language of the text") @RequestHeader(value = "Accept-Language", required = false)
            String acceptLanguage) {
        return service.list(projectId, status, type, locale, engine, acceptLanguage);
    }

    @Operation(operationId = "getRecommendation",
            summary = "One recommendation with its text, evidence quotes, affected prompts and cited domains")
    @ApiResponse(responseCode = "200", description = "Recommendation")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or recommendation in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/recommendations/{recommendationId}")
    public RecommendationDetail get(
            @PathVariable UUID projectId,
            @PathVariable UUID recommendationId,
            @Parameter(description = "Interface language of the text") @RequestHeader(value = "Accept-Language", required = false)
            String acceptLanguage) {
        return service.get(projectId, recommendationId, acceptLanguage);
    }

    @Operation(operationId = "changeRecommendationStatus",
            summary = "Move a recommendation: open ↔ in_progress → done, any → dismissed, dismissed → open")
    @ApiResponse(responseCode = "200", description = "The recommendation after the change")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "limit=verification: the plan does not offer marking done", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or recommendation in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "reason=invalid_transition", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown status", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/v1/projects/{projectId}/recommendations/{recommendationId}")
    public RecommendationDetail changeStatus(
            @PathVariable UUID projectId,
            @PathVariable UUID recommendationId,
            @RequestBody RecommendationStatusChange body,
            @Parameter(description = "Interface language of the text") @RequestHeader(value = "Accept-Language", required = false)
            String acceptLanguage) {
        return service.changeStatus(projectId, recommendationId, body.status(), acceptLanguage);
    }
}
