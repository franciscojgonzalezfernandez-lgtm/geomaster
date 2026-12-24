package com.geomaster.core.notifications;

import com.geomaster.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's email choices (notifications REQ-7, REQ-8). The user comes from the service token. */
@RestController
public class NotificationPreferencesController {

    public record UpdateNotificationsRequest(Boolean scanEmails, Boolean weeklySummary) {}

    public record NotificationsResponse(boolean scanEmails, boolean weeklySummary) {}

    private final NotificationPreferences preferences;

    public NotificationPreferencesController(NotificationPreferences preferences) {
        this.preferences = preferences;
    }

    @Operation(summary = "Choose which emails the user gets; a missing field keeps its value")
    @ApiResponse(responseCode = "200", description = "The choices after the change")
    @ApiResponse(responseCode = "401", description = "Missing or invalid service token", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/v1/users/me/notifications")
    public NotificationsResponse update(@RequestBody UpdateNotificationsRequest body) {
        NotificationPreferences.Choice c = preferences.update(TenantContext.userId(), body.scanEmails(), body.weeklySummary());
        return new NotificationsResponse(c.scanEmails(), c.weeklySummary());
    }
}
