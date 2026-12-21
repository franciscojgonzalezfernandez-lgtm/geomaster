package com.geomaster.core.audit;

import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.tenant.TenantContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read the latest web audit and ask for a new one (web-audit REQ-6, REQ-10). */
public class AuditService {

    /** A user may re-run the audit at most this often. */
    static final Duration MIN_RERUN_INTERVAL = Duration.ofMinutes(10);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ProjectService projects;
    private final AuditRepository audits;

    private final WorkSignal signal;

    public AuditService(ProjectService projects, AuditRepository audits, WorkSignal signal) {
        this.signal = signal;
        this.projects = projects;
        this.audits = audits;
    }

    public AuditViews.ProjectAudit get(UUID projectId) {
        projects.get(projectId); // membership + 404
        UUID account = TenantContext.accountId();
        AuditViews.Audit latest = audits.latestDone(account, projectId).map(AuditService::view).orElse(null);
        AuditViews.Run run = audits.latestAttempt(account, projectId)
                .map(a -> new AuditViews.Run(a.status(), a.reason(), a.requestedAt(), a.finishedAt())).orElse(null);
        return new AuditViews.ProjectAudit(latest, run);
    }

    public AuditViews.ProjectAudit rerun(UUID projectId) {
        projects.get(projectId);
        switch (audits.requestManual(TenantContext.accountId(), projectId, MIN_RERUN_INTERVAL)) {
            case ALREADY_ACTIVE -> throw new AuditRefusedException("already_active", "An audit of this project is already queued or running");
            case TOO_SOON -> throw new AuditRefusedException("too_soon", "The site was audited a few minutes ago");
            case QUEUED -> signal.wake(WorkSignal.AUDIT); // idle-database REQ-4
        }
        return get(projectId);
    }

    @SuppressWarnings("unchecked") // evidence is a JSON object written by AuditRepository.checksJson
    static AuditViews.Audit view(AuditRepository.Done d) {
        List<AuditViews.Check> checks = new ArrayList<>();
        for (JsonNode c : JSON.readTree(d.checks())) {
            checks.add(new AuditViews.Check(c.path("id").asString(), c.path("weight").asInt(),
                    c.path("outcome").asString(), c.path("fraction").asDouble(),
                    JSON.treeToValue(c.path("evidence"), Map.class)));
        }
        return new AuditViews.Audit(d.version(), d.score(), d.finishedAt(), checks);
    }
}
