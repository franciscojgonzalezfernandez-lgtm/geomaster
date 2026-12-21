package com.geomaster.core.audit;

import java.util.List;
import java.util.Map;

/** An audit's score (0–100) and checks (web-audit REQ-1, REQ-2). */
public record AuditResult(String version, double score, List<Check> checks) {

    public enum Outcome { PASS, PARTIAL, FAIL, NOT_APPLICABLE }

    /**
     * @param fraction 1 for pass, 0 for fail, the share in between for partial; 0 when not applicable
     * @param evidence what decided the result, as stable keys and values (shown to the user, never prose)
     */
    public record Check(String id, int weight, Outcome outcome, double fraction, Map<String, Object> evidence) {
    }
}
