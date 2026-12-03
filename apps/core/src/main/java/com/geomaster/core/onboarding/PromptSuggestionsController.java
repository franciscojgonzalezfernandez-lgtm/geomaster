package com.geomaster.core.onboarding;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** AI-suggested prompt sets for a project (onboarding-agent REQ-1..REQ-12). */
@RestController
public class PromptSuggestionsController {

    public record ProfileResponse(String brand, String category, String offering, String location) {}

    public record SuggestionResponse(String locale, String topic, String text) {}

    /** {@code siteRead = false}: the home page could not be read, suggestions rely on domain and location (REQ-6). */
    public record PromptSuggestionsResponse(boolean siteRead, ProfileResponse profile, List<SuggestionResponse> suggestions) {}

    private final PromptSuggestionService service;

    public PromptSuggestionsController(PromptSuggestionService service) {
        this.service = service;
    }

    @Operation(summary = "Suggest a prompt set per measurement language across the six topics, sized to the plan's free prompt slots; nothing is stored")
    @ApiResponse(responseCode = "200", description = "Suggestions to review and accept")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "No free prompt slot in the plan (limit, allowed)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Suggestions unavailable (reason = suggestions_unavailable)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/v1/projects/{projectId}/prompt-suggestions")
    public PromptSuggestionsResponse suggest(@PathVariable UUID projectId) {
        PromptSuggestionService.Suggestions s = service.suggest(projectId);
        PromptSuggester.Profile p = s.profile();
        return new PromptSuggestionsResponse(s.siteRead(),
                p == null ? null : new ProfileResponse(p.brand(), p.category(), p.offering(), p.location()),
                s.suggestions().stream().map(x -> new SuggestionResponse(x.locale(), x.topic(), x.text())).toList());
    }
}
