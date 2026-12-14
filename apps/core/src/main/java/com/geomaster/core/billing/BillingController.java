package com.geomaster.core.billing;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/** The current account's plan and Stripe subscription mirror (specs/billing T5). */
@RestController
@RequestMapping("/v1/billing")
public class BillingController {

    public record SubscriptionResponse(
            String stripeCustomerId,
            String stripeSubscriptionId,
            String planId,
            String billingInterval,
            String currency,
            String status,
            Instant currentPeriodEnd,
            boolean cancelAtPeriodEnd) {

        static SubscriptionResponse of(AccountBilling b) {
            return new SubscriptionResponse(b.stripeCustomerId(), b.stripeSubscriptionId(), b.planId(),
                    b.billingInterval(), b.currency(), b.status(), b.currentPeriodEnd(), b.cancelAtPeriodEnd());
        }
    }

    /** {@code planId} is the account's effective plan; {@code subscription} is null before any checkout. */
    public record BillingResponse(String planId, SubscriptionResponse subscription, boolean applied) {
        static BillingResponse of(BillingService.Result r) {
            return new BillingResponse(r.account().planId(), r.billing().map(SubscriptionResponse::of).orElse(null), r.applied());
        }
    }

    private final BillingService service;

    public BillingController(BillingService service) {
        this.service = service;
    }

    @Operation(summary = "The current account's plan and subscription")
    @ApiResponse(responseCode = "200", description = "Plan and subscription")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not a member of the token's account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public BillingResponse current() {
        return BillingResponse.of(service.current());
    }

    @Operation(summary = "Apply a Stripe subscription snapshot (web, after a verified webhook)",
            description = "Idempotent on eventId; older or superseded events change nothing (applied=false).")
    @ApiResponse(responseCode = "200", description = "Plan and subscription after the snapshot")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Caller is not an account owner", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not a member of the token's account", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Invalid snapshot", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/subscription")
    public BillingResponse apply(@RequestBody SubscriptionSnapshot snapshot) {
        return BillingResponse.of(service.apply(snapshot));
    }
}
