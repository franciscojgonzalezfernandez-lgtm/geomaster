package com.geomaster.core.onboarding;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Competitor suggestions of the onboarding agent (onboarding-agent REQ-19, FR-ONB-02). */
@RestController
@RequestMapping("/v1/projects/{projectId}/competitor-suggestions")
public class CompetitorSuggestionsController {

    /** {@code domain} is null when the model is not sure of it. */
    public record CompetitorSuggestion(String name, String domain) {}

    /** {@code siteRead = false}: the home page was not read. {@code suggestions} may be empty. */
    public record CompetitorSuggestionsResponse(boolean siteRead, List<CompetitorSuggestion> suggestions) {}

    private final CompetitorSuggestionService service;

    public CompetitorSuggestionsController(CompetitorSuggestionService service) {
        this.service = service;
    }

    @Operation(operationId = "suggestCompetitors", summary = "Suggest competitors for the plan's free competitorsPerDomain slots; nothing is stored, add the accepted ones as brands")
    @ApiResponse(responseCode = "200", description = "Suggestions, closest competitor first; empty when none is known")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "No free competitor slot (limit = competitorsPerDomain, allowed)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Suggestions unavailable (reason = suggestions_unavailable)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public CompetitorSuggestionsResponse suggest(@PathVariable UUID projectId) {
        CompetitorSuggestionService.Suggestions s = service.suggest(projectId);
        return new CompetitorSuggestionsResponse(s.siteRead(),
                s.suggestions().stream().map(c -> new CompetitorSuggestion(c.name(), c.domain())).toList());
    }
}
