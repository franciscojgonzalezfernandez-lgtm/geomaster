package com.geomaster.core.artifacts;

import com.geomaster.core.artifacts.ArtifactViews.ArtifactCreate;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactDetail;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactEdit;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactList;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Artifacts of a project's recommendations (artifacts REQ-15..REQ-21), account-scoped. */
@RestController
public class ArtifactsController {

    private static final String PROBLEM = "application/problem+json";

    private final ArtifactService service;

    public ArtifactsController(ArtifactService service) {
        this.service = service;
    }

    @Operation(operationId = "createArtifact",
            summary = "Ask for a brief, FAQ or schema from a recommendation; written in the background, poll getArtifact")
    @ApiResponse(responseCode = "202", description = "Accepted: status generating")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "limit=artifacts: the month's allowance is used", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or recommendation in this account", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "reason=already_generating", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown type, or reason=type_not_allowed for this recommendation", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "reason=budget_paused or artifacts_disabled", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/v1/projects/{projectId}/recommendations/{recommendationId}/artifacts")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ArtifactSummary create(@PathVariable UUID projectId, @PathVariable UUID recommendationId,
                                  @RequestBody ArtifactCreate body) {
        return service.create(projectId, recommendationId, body.type());
    }

    @Operation(operationId = "listArtifacts",
            summary = "A recommendation's artifacts, every version, with the types it offers and the month's remaining count")
    @ApiResponse(responseCode = "200", description = "List")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or recommendation in this account", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/recommendations/{recommendationId}/artifacts")
    public ArtifactList list(@PathVariable UUID projectId, @PathVariable UUID recommendationId) {
        return service.list(projectId, recommendationId);
    }

    @Operation(operationId = "getArtifact", summary = "One artifact with its content, the user's edit, sources and cost")
    @ApiResponse(responseCode = "200", description = "Artifact")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or artifact in this account", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/artifacts/{artifactId}")
    public ArtifactDetail get(@PathVariable UUID projectId, @PathVariable UUID artifactId) {
        return service.get(projectId, artifactId);
    }

    @Operation(operationId = "editArtifact", summary = "Save or clear the user's edit; the generated version is kept")
    @ApiResponse(responseCode = "200", description = "Artifact after the edit")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or artifact in this account", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "reason=not_ready", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Edit too large", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/v1/projects/{projectId}/artifacts/{artifactId}")
    public ArtifactDetail edit(@PathVariable UUID projectId, @PathVariable UUID artifactId, @RequestBody ArtifactEdit body) {
        return service.edit(projectId, artifactId, body.editedContent());
    }

    @Operation(operationId = "regenerateArtifact", summary = "Write a new version of the artifact; counts against the monthly limit")
    @ApiResponse(responseCode = "202", description = "Accepted: the new version, status generating")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "limit=artifacts", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or artifact in this account", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "reason=already_generating", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "reason=budget_paused or artifacts_disabled", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/v1/projects/{projectId}/artifacts/{artifactId}/regenerate")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ArtifactSummary regenerate(@PathVariable UUID projectId, @PathVariable UUID artifactId) {
        return service.regenerate(projectId, artifactId);
    }
}
