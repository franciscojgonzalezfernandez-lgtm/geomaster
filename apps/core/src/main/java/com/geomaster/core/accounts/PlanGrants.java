package com.geomaster.core.accounts;

import com.geomaster.core.plans.Plans;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Operator-granted plans by email (REQ-19), read from {@code geomaster.accounts.plan-grants}
 * ({@code PLAN_GRANTS}): a comma-separated list of {@code email=planId}. Lets the owner and beta
 * testers use paid plans before billing exists. Every plan id must exist in {@code plans.json}, so a
 * typo stops core at boot instead of failing at sign-in. Emails come from the environment only.
 */
@Component
public class PlanGrants {

    private final Map<String, String> byEmail;

    public PlanGrants(@Value("${geomaster.accounts.plan-grants:}") String spec, Plans plans) {
        this.byEmail = parse(spec, plans);
    }

    /** The plan granted to {@code email}, if any (case-insensitive, like {@code app_user.email}). */
    public Optional<String> planFor(String email) {
        return email == null ? Optional.empty() : Optional.ofNullable(byEmail.get(normalise(email)));
    }

    static Map<String, String> parse(String spec, Plans plans) {
        Map<String, String> grants = new HashMap<>();
        if (spec == null || spec.isBlank()) {
            return Map.of();
        }
        for (String entry : spec.split(",")) {
            if (entry.isBlank()) {
                continue;
            }
            int eq = entry.indexOf('=');
            String email = eq < 0 ? "" : normalise(entry.substring(0, eq));
            String planId = eq < 0 ? "" : entry.substring(eq + 1).trim();
            if (email.isEmpty() || !email.contains("@") || planId.isEmpty()) {
                // Never echo the entry: it holds an email address.
                throw new IllegalStateException("geomaster.accounts.plan-grants: each entry must be email=planId");
            }
            if (plans.find(planId).isEmpty()) {
                throw new IllegalStateException("geomaster.accounts.plan-grants: unknown plan id '" + planId + "'");
            }
            grants.put(email, planId);
        }
        return Map.copyOf(grants);
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
