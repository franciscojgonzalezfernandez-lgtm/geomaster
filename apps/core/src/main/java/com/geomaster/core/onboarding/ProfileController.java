package com.geomaster.core.onboarding;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Infer, read and confirm a project's business profile (onboarding-agent REQ-18, FR-ONB-01). */
@RestController
@RequestMapping("/v1/projects/{projectId}/profile")
public class ProfileController {

    /** {@code siteRead = false}: the home page was not read. {@code confirmed = false}: inferred, waiting for the user. */
    public record BusinessProfileResponse(String brand, String category, String offering, String location,
                                          boolean siteRead, boolean confirmed) {
        static BusinessProfileResponse of(ProfileRepository.Stored p) {
            return new BusinessProfileResponse(p.brand(), p.category(), p.offering(), p.location(), p.siteRead(),
                    p.confirmedAt() != null);
        }
    }

    /** {@code profile} is null before any inference or confirmation. */
    public record ProjectProfileResponse(BusinessProfileResponse profile) {}

    /** {@code brand} and {@code category} are required; every field is one line of at most 200 characters. */
    public record ConfirmProfileRequest(String brand, String category, String offering, String location) {}

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    @Operation(operationId = "getProfile", summary = "The project's business profile, if any")
    @ApiResponse(responseCode = "200", description = "Profile (null when none)")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public ProjectProfileResponse get(@PathVariable UUID projectId) {
        return new ProjectProfileResponse(service.get(projectId).map(BusinessProfileResponse::of).orElse(null));
    }

    @Operation(operationId = "inferProfile", summary = "Infer the business profile from the home page and store it for the user to confirm; a stored profile is returned without a new model call")
    @ApiResponse(responseCode = "200", description = "The stored profile")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Inference unavailable (reason = suggestions_unavailable)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/inference")
    public BusinessProfileResponse infer(@PathVariable UUID projectId) {
        return BusinessProfileResponse.of(service.infer(projectId));
    }

    @Operation(operationId = "confirmProfile", summary = "Confirm or correct the business profile; later prompt suggestions are based on it")
    @ApiResponse(responseCode = "200", description = "The confirmed profile")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such project in this account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Missing or too long value (field)", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping
    public BusinessProfileResponse confirm(@PathVariable UUID projectId, @RequestBody ConfirmProfileRequest r) {
        return BusinessProfileResponse.of(service.confirm(projectId, r.brand(), r.category(), r.offering(), r.location()));
    }
}
