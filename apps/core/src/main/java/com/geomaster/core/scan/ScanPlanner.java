package com.geomaster.core.scan;

import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.observability.ScanTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import com.geomaster.core.plans.Plan;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProvidersProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Starts a scan (REQ-3..REQ-6, REQ-18): checks the budget guard, the one-active-scan rule and the
 * plan's scan frequency, then fans the project's active prompts out into one {@code scan_unit} per
 * prompt × engine × language × sample, gated by the plan in {@code plans.json}. Everything happens in
 * one transaction under a lock on the account row, so two concurrent starts cannot both pass.
 *
 * <p>Called by the scans API (manual, T6) and the weekly scheduler (T10) with an explicit account id,
 * never from the request's tenant context alone, so the scheduler can use it too.
 */
@Service
public class ScanPlanner {

    /** Engine priority: a 1-engine plan measures ChatGPT (Free = ChatGPT, PRD). */
    static final List<Engine> ENGINE_ORDER = List.of(Engine.OPENAI, Engine.GEMINI, Engine.CLAUDE);
    /** Canonical language order, used when a downgraded plan allows fewer languages than a project has. */
    static final List<String> LOCALE_ORDER = List.of("en", "de", "fr", "es");
    static final int BASELINE_SAMPLES = 2;
    static final int WEEKLY_INTERVAL_DAYS = 7;
    /** A key run starts this long after the weekly scan, and never in the last day before the next one (REQ-25). */
    static final int KEY_RUN_AFTER_DAYS = 3;
    static final int KEY_RUN_UNTIL_DAYS = WEEKLY_INTERVAL_DAYS - 1;

    public enum Trigger { MANUAL, SCHEDULE }

    /** {@code KEY} asks only the key prompts and stays out of the score (REQ-25, REQ-26). */
    enum Scope {
        FULL, KEY;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final JdbcClient db;
    private final Plans plans;
    private final ProvidersProperties providers;
    private final BudgetGuard budget;
    private final ScanTelemetry telemetry;
    private final WorkSignal signal;
    private final JsonMapper json = JsonMapper.builder().build();

    public ScanPlanner(JdbcClient db, Plans plans, ProvidersProperties providers, BudgetGuard budget,
                       ScanTelemetry telemetry, WorkSignal signal) {
        this.db = db;
        this.plans = plans;
        this.providers = providers;
        this.budget = budget;
        this.telemetry = telemetry;
        this.signal = signal;
    }

    /**
     * Start a scan of {@code projectId} for {@code accountId}.
     *
     * @throws NotFoundException     the project does not exist in this account
     * @throws ScanRefusedException  the scan may not start; the reason says why
     */
    @Transactional
    public ScanPlan start(UUID accountId, UUID projectId, Trigger trigger) {
        return start(accountId, projectId, trigger, Scope.FULL);
    }

    /** Start the week's second measurement of the project's key prompts (REQ-25); refusals as in {@link #start}. */
    @Transactional
    public ScanPlan startKeyRun(UUID accountId, UUID projectId) {
        return start(accountId, projectId, Trigger.SCHEDULE, Scope.KEY);
    }

    private ScanPlan start(UUID accountId, UUID projectId, Trigger trigger, Scope scope) {
        Span span = telemetry.startPlan(accountId, projectId, trigger.name().toLowerCase());
        span.setAttribute("geomaster.scan.scope", scope.id());
        try {
            ScanPlan plan = plan(accountId, projectId, trigger, scope);
            telemetry.planned(span, plan.scanId(), plan.units(), plan.samples());
            return plan;
        } catch (ScanRefusedException e) {
            span.setAttribute("geomaster.scan.refused", e.reason().name().toLowerCase());
            throw e;
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private ScanPlan plan(UUID accountId, UUID projectId, Trigger trigger, Scope scope) {
        String planId = db.sql("SELECT plan_id FROM account WHERE id = :a FOR UPDATE")
                .param("a", accountId).query(String.class).optional()
                .orElseThrow(() -> new NotFoundException("account"));
        Plan plan = plans.get(planId);

        String projectStatus = db.sql("SELECT status FROM project WHERE id = :p AND account_id = :a")
                .param("p", projectId).param("a", accountId).query(String.class).optional()
                .orElseThrow(() -> new NotFoundException("project"));
        if (!"active".equals(projectStatus)) {
            throw new ScanRefusedException(ScanRefusedException.Reason.PROJECT_INACTIVE, "project is " + projectStatus);
        }

        BudgetGuard.Decision decision = budget.allowScan(accountId, planId);
        if (!decision.allowed()) {
            throw new ScanRefusedException(ScanRefusedException.Reason.BUDGET, decision.reason());
        }

        requireNoActiveScan(accountId, projectId);
        if (scope == Scope.KEY) {
            requireKeyRunDue(accountId, projectId);
        } else {
            requireFrequency(accountId, projectId, plan);
        }

        List<Engine> engines = engines(plan);
        if (engines.isEmpty()) {
            throw new ScanRefusedException(ScanRefusedException.Reason.NO_ENGINES,
                    "no engine allowed by plan " + planId + " is enabled");
        }
        List<String> locales = locales(projectId, accountId, plan);
        List<UUID> prompts = prompts(projectId, accountId, locales, plan);
        if (scope == Scope.KEY) {
            List<UUID> key = keyPrompts(accountId, plan);
            prompts = prompts.stream().filter(key::contains).toList();
        }
        if (prompts.isEmpty()) {
            throw new ScanRefusedException(ScanRefusedException.Reason.NO_PROMPTS,
                    "no active " + (scope == Scope.KEY ? "key " : "") + "prompts in " + locales);
        }

        int samples = scope == Scope.FULL && isFirstScan(accountId, projectId) ? BASELINE_SAMPLES : 1;
        int units = prompts.size() * engines.size() * samples;
        UUID scanId;
        try {
            scanId = db.sql("""
                    INSERT INTO scan (account_id, project_id, trigger, scope, samples, units_total, versions)
                    VALUES (:a, :p, :t, :scope, :n, :u, CAST(:v AS jsonb))
                    RETURNING id
                    """)
                    .param("a", accountId).param("p", projectId)
                    .param("t", trigger.name().toLowerCase()).param("scope", scope.id())
                    .param("n", samples).param("u", units).param("v", versions(engines))
                    .query(UUID.class).single();
        } catch (DuplicateKeyException e) {
            // uq_scan_one_active_per_project: the database is the last line of defence (REQ-6).
            throw new ScanRefusedException(ScanRefusedException.Reason.ALREADY_ACTIVE, "a scan is already queued or running");
        }

        int inserted = db.sql("""
                INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample)
                SELECT :a, :s, p.id, p.current_version, e.engine, p.locale, g.sample
                FROM prompt p
                CROSS JOIN unnest(CAST(:engines AS text[])) AS e(engine)
                CROSS JOIN generate_series(1, :samples) AS g(sample)
                WHERE p.account_id = :a AND p.id = ANY(CAST(:ids AS uuid[]))
                """)
                .param("a", accountId).param("s", scanId)
                .param("engines", engines.stream().map(Engine::id).toArray(String[]::new))
                .param("samples", samples)
                .param("ids", prompts.toArray(UUID[]::new))
                .update();
        if (inserted != units) {
            throw new IllegalStateException("planned " + units + " units but inserted " + inserted);
        }
        engines.forEach(e -> signal.wake(WorkSignal.scan(e.id()))); // after commit (idle-database REQ-4)
        return new ScanPlan(scanId, engines, locales, prompts.size(), samples, units);
    }

    private void requireNoActiveScan(UUID accountId, UUID projectId) {
        boolean active = db.sql("""
                SELECT EXISTS (SELECT 1 FROM scan WHERE project_id = :p AND account_id = :a
                               AND status IN ('queued', 'running'))
                """).param("p", projectId).param("a", accountId).query(Boolean.class).single();
        if (active) {
            throw new ScanRefusedException(ScanRefusedException.Reason.ALREADY_ACTIVE, "a scan is already queued or running");
        }
    }

    /** REQ-5: `once` → one scan per project ever; `weekly` → one per 7 days. Failed scans do not count. */
    private void requireFrequency(UUID accountId, UUID projectId, Plan plan) {
        String window = "once".equals(plan.scanFrequency())
                ? ""
                : " AND created_at > now() - make_interval(days => " + WEEKLY_INTERVAL_DAYS + ")";
        boolean used = db.sql("SELECT EXISTS (SELECT 1 FROM scan WHERE project_id = :p AND account_id = :a"
                        + " AND scope = 'full' AND status <> 'failed'" + window + ")")
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
        if (used) {
            throw new ScanRefusedException(ScanRefusedException.Reason.FREQUENCY,
                    "once".equals(plan.scanFrequency())
                            ? "plan " + plan.id() + " includes one scan per project"
                            : "one scan per project every " + WEEKLY_INTERVAL_DAYS + " days");
        }
    }

    /** REQ-25: one key run per weekly scan, in its window; a failed one is repaired, not started again. */
    private void requireKeyRunDue(UUID accountId, UUID projectId) {
        boolean due = db.sql("SELECT EXISTS (SELECT 1 FROM project p WHERE p.id = :p AND p.account_id = :a AND " + KEY_RUN_DUE + ")")
                .param("p", projectId).param("a", accountId).param("from", KEY_RUN_AFTER_DAYS).param("until", KEY_RUN_UNTIL_DAYS)
                .query(Boolean.class).single();
        if (!due) {
            throw new ScanRefusedException(ScanRefusedException.Reason.FREQUENCY, "no key run is due for this project");
        }
    }

    /** Project {@code p} has a weekly scan {@code :from} to {@code :until} days old and no key run since. */
    static final String KEY_RUN_DUE = """
            EXISTS (SELECT 1 FROM scan w
                    WHERE w.project_id = p.id AND w.account_id = p.account_id AND w.scope = 'full'
                      AND w.status IN ('completed', 'partial')
                      AND w.created_at <= now() - make_interval(days => :from)
                      AND w.created_at > now() - make_interval(days => :until)
                      AND NOT EXISTS (SELECT 1 FROM scan k
                                      WHERE k.project_id = p.id AND k.account_id = p.account_id
                                        AND k.created_at > w.created_at AND (k.scope = 'key' OR k.status <> 'failed')))
            """;

    /** The first N engines in priority order (N from the plan) that are enabled in configuration. */
    List<Engine> engines(Plan plan) {
        List<Engine> out = new ArrayList<>();
        for (Engine e : ENGINE_ORDER.subList(0, Math.min(plan.engines(), ENGINE_ORDER.size()))) {
            ProvidersProperties.EngineProperties cfg = providers.engines().get(e.id());
            if (cfg != null && cfg.enabled()) {
                out.add(e);
            }
        }
        return out;
    }

    private List<String> locales(UUID projectId, UUID accountId, Plan plan) {
        List<String> projectLocales = db.sql("""
                SELECT l.locale FROM project_language l JOIN project p ON p.id = l.project_id
                WHERE p.id = :p AND p.account_id = :a
                """).param("p", projectId).param("a", accountId).query(String.class).list();
        return LOCALE_ORDER.stream().filter(projectLocales::contains).limit(plan.languages()).toList();
    }

    /** Active prompts in the measured languages, oldest first, capped at the plan's prompt limit. */
    private List<UUID> prompts(UUID projectId, UUID accountId, List<String> locales, Plan plan) {
        if (locales.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                SELECT id FROM prompt
                WHERE project_id = :p AND account_id = :a AND deleted_at IS NULL
                  AND locale = ANY(CAST(:locales AS text[]))
                ORDER BY created_at, id
                LIMIT :limit
                """)
                .param("p", projectId).param("a", accountId)
                .param("locales", locales.toArray(String[]::new))
                .param("limit", plan.prompts() == null ? Integer.MAX_VALUE : plan.prompts())
                .query(UUID.class).list();
    }

    /** The account's key prompts, oldest first, capped at the plan's limit in case it was downgraded. */
    private List<UUID> keyPrompts(UUID accountId, Plan plan) {
        return db.sql("""
                SELECT id FROM prompt WHERE account_id = :a AND is_key AND deleted_at IS NULL
                ORDER BY created_at, id
                LIMIT :limit
                """)
                .param("a", accountId).param("limit", plan.keyPrompts() == null ? Integer.MAX_VALUE : plan.keyPrompts())
                .query(UUID.class).list();
    }

    /** REQ-4: the baseline (2 samples) until the project has a scan with answers. */
    private boolean isFirstScan(UUID accountId, UUID projectId) {
        return !db.sql("""
                SELECT EXISTS (SELECT 1 FROM scan WHERE project_id = :p AND account_id = :a AND scope = 'full'
                               AND status IN ('completed', 'partial'))
                """).param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    /** NFR-13: the models and price versions this scan uses; formula/extractor slots are filled later. */
    private String versions(List<Engine> engines) {
        Map<String, Object> models = new LinkedHashMap<>();
        for (Engine e : engines) {
            ProvidersProperties.EngineProperties cfg = providers.engine(e);
            models.put(e.id(), Map.of("model", cfg.model(), "priceVersion", cfg.prices().version()));
        }
        return json.writeValueAsString(Map.of("engines", models));
    }
}
