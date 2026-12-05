package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** GEO Score read endpoints for the Overview (geo-score REQ-12..REQ-16), account-scoped. */
@RestController
public class ScoreController {

    private final ScoreSummaryService summaries;
    private final ScoreHistoryService histories;
    private final PromptsViewService prompts;
    private final CompetitorsViewService competitors;
    private final CitationsViewService citations;

    public ScoreController(ScoreSummaryService summaries, ScoreHistoryService histories, PromptsViewService prompts,
                           CompetitorsViewService competitors, CitationsViewService citations) {
        this.summaries = summaries;
        this.histories = histories;
        this.prompts = prompts;
        this.competitors = competitors;
        this.citations = citations;
    }

    @Operation(operationId = "getScoreSummary",
            summary = "GEO Score with its 95 % interval, the five axes, per-engine answers and share of voice over the latest window, optionally filtered")
    @ApiResponse(responseCode = "200", description = "Summary; state no_data or scanning with empty figures until a scan is analysed")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown engine, locale or topic", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/score")
    public ScoreSummaryView summary(
            @PathVariable UUID projectId,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}))
            @RequestParam(required = false) String topic) {
        return summaries.summary(projectId, engine, locale, topic);
    }

    @Operation(operationId = "getScoreHistory",
            summary = "GEO Score per stored snapshot in time order, with markers where a formula, extractor, resolver or model version changed; bounded by the plan's history months")
    @ApiResponse(responseCode = "200", description = "History; empty points until a snapshot exists. projection: current score plus the open recommendations' point ranges over 4 scans ahead, capped at 100; null without a sufficient latest point or open recommendations")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "from is not a date", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/score/history")
    public ScoreHistoryView history(
            @PathVariable UUID projectId,
            @Parameter(description = "Earliest window end date (YYYY-MM-DD, UTC); the plan's history limit still applies",
                    schema = @Schema(type = "string", format = "date"))
            @RequestParam(required = false) String from) {
        return histories.history(projectId, from);
    }

    @Operation(operationId = "getPromptsView",
            summary = "Prompts view over the latest window, optionally filtered: per topic the own brand's presence with its 95 % interval and mention sentiment; per prompt and engine the answers, hits and the brand named first most often")
    @ApiResponse(responseCode = "200", description = "Prompts view; state no_data or scanning with empty lists until a scan is analysed")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown engine, locale or topic", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/score/prompts")
    public PromptsView promptsView(
            @PathVariable UUID projectId,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}))
            @RequestParam(required = false) String topic) {
        return prompts.view(projectId, engine, locale, topic);
    }

    @Operation(operationId = "getCompetitorsView",
            summary = "Competitors view over the latest window, optionally filtered: for the own brand and every tracked competitor, mention rate and share of voice with 95 % intervals and mean position, overall, per engine and per language")
    @ApiResponse(responseCode = "200", description = "Competitors view; state no_data or scanning with no brands until a scan is analysed")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown engine, locale or topic", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/score/competitors")
    public CompetitorsView competitorsView(
            @PathVariable UUID projectId,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}))
            @RequestParam(required = false) String topic) {
        return competitors.view(projectId, engine, locale, topic);
    }

    @Operation(operationId = "getCitationsView",
            summary = "Cited pages over the latest window, optionally filtered: domains and URLs the answers cite, with class (own, competitor, third party), answers and engines citing each, ordered by answers (top 50 domains, top 10 URLs each)")
    @ApiResponse(responseCode = "200", description = "Cited pages; state no_data or scanning with no domains until a scan is analysed")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown engine, locale, topic or class", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/citations")
    public CitationsView citationsView(
            @PathVariable UUID projectId,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}))
            @RequestParam(required = false) String topic,
            @Parameter(name = "class", schema = @Schema(allowableValues = {"own", "competitor", "third_party"}))
            @RequestParam(name = "class", required = false) String citationClass) {
        return citations.view(projectId, engine, locale, topic, citationClass);
    }
}
