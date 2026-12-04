package com.geomaster.core.dashboard;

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

/** Literal answers behind the dashboard's figures (dashboard REQ-1..REQ-3, REQ-8), account-scoped. */
@RestController
public class AnswersController {

    private final AnswersService answers;

    public AnswersController(AnswersService answers) {
        this.answers = answers;
    }

    @Operation(operationId = "listAnswers",
            summary = "Literal answers with mentions and citations, newest scan first; defaults to the score window's scans")
    @ApiResponse(responseCode = "200", description = "A page of answers; nextCursor is null on the last page")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or scan in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Unknown filter value, bad cursor or limit out of range", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/answers")
    public AnswerView.AnswerPage list(
            @PathVariable UUID projectId,
            @Parameter(description = "One scan instead of the score window") @RequestParam(required = false) UUID scanId,
            @Parameter(schema = @Schema(allowableValues = {"openai", "gemini", "claude"}))
            @RequestParam(required = false) String engine,
            @Parameter(schema = @Schema(allowableValues = {"en", "de", "fr", "es"}))
            @RequestParam(required = false) String locale,
            @Parameter(schema = @Schema(allowableValues = {"reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison"}))
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) UUID promptId,
            @Parameter(description = "Only answers that do (true) or do not (false) mention the own brand")
            @RequestParam(required = false) Boolean mentioned,
            @Parameter(description = "Only answers that mention this brand") @RequestParam(required = false) UUID brandId,
            @Parameter(description = "nextCursor from the previous page") @RequestParam(required = false) String cursor,
            @Parameter(schema = @Schema(minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(required = false) Integer limit) {
        return answers.list(projectId,
                new AnswersService.Filters(scanId, engine, locale, topic, promptId, mentioned, brandId, cursor, limit));
    }

    @Operation(operationId = "getAnswer", summary = "One literal answer with mentions and citations (deep links)")
    @ApiResponse(responseCode = "200", description = "The answer")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project or answer in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/v1/projects/{projectId}/answers/{unitId}")
    public AnswerView one(@PathVariable UUID projectId, @PathVariable UUID unitId) {
        return answers.one(projectId, unitId);
    }
}
