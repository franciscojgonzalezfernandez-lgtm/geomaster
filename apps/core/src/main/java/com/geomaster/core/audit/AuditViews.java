package com.geomaster.core.audit;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** API views of the web audit (web-audit REQ-10). */
public final class AuditViews {

    private AuditViews() {
    }

    @Schema(name = "ProjectAudit")
    public record ProjectAudit(
            @Schema(description = "The latest successful audit; null before the first") Audit latest,
            @Schema(description = "The latest audit request in any state; null when none") Run run) {
    }

    @Schema(name = "WebAudit")
    public record Audit(
            @Schema(description = "Checks and weights version, e.g. audit-1") String version,
            @Schema(description = "0–100: weighted share of applicable checks passed (the GEO Score's T axis)") double score,
            OffsetDateTime auditedAt,
            List<Check> checks) {
    }

    @Schema(name = "WebAuditCheck")
    public record Check(
            @Schema(allowableValues = {"ai_bots", "llms_txt", "structured_data", "sitemap", "content_without_js", "hreflang"}) String id,
            int weight,
            @Schema(allowableValues = {"pass", "partial", "fail", "not_applicable"}) String outcome,
            @Schema(description = "1 pass, 0 fail, the share in between for partial") double fraction,
            @Schema(description = "What decided the outcome: blocked (bots), status, problem, blocks, invalid, types, source, urls, words, minWords, found, missing, languages, robotsStatus") Map<String, Object> evidence) {
    }

    @Schema(name = "WebAuditRun")
    public record Run(
            @Schema(allowableValues = {"queued", "running", "done", "failed"}) String status,
            @Schema(description = "Why it failed, e.g. home_http_404, home_io_error; null otherwise") String reason,
            OffsetDateTime requestedAt,
            OffsetDateTime finishedAt) {
    }
}
