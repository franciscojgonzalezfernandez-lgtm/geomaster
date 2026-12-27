package com.geomaster.core.plans;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Plan limits loaded from {@code packages/plans/plans.json}, the single source of truth
 * (REQ-11, FR-BIL-03, ADR-0010). The build copies that file onto the classpath as
 * {@code plans/plans.json}; core never hard-codes a limit.
 *
 * <p>Loading is strict and fails fast at startup: every plan must list exactly the known fields
 * (a limit is unlimited only when it is an explicit {@code null}, never because a key is missing
 * or misspelled), ids are unique and numbers are non-negative.
 */
public final class Plans {

    public static final String CLASSPATH_LOCATION = "plans/plans.json";

    private static final Set<String> FIELDS = Set.of(
            "id", "selfServe", "priceChfMonthly", "domains", "prompts", "engines", "languages",
            "scanFrequency", "keyPrompts", "competitorsPerDomain", "artifactsPerMonth", "seats", "historyMonths",
            "consultingMinutesPerMonth", "recommendationsVisible", "recommendationVerification");
    private static final Set<String> SCAN_FREQUENCIES = Set.of("once", "weekly");

    private final Map<String, Plan> byId;

    private Plans(Map<String, Plan> byId) {
        this.byId = byId;
    }

    /** Load from the classpath copy of {@code packages/plans/plans.json}. */
    public static Plans fromClasspath() {
        try (InputStream in = Plans.class.getClassLoader().getResourceAsStream(CLASSPATH_LOCATION)) {
            if (in == null) {
                throw new IllegalStateException(CLASSPATH_LOCATION + " not on the classpath (copied from packages/plans by the build)");
            }
            return parse(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + CLASSPATH_LOCATION, e);
        }
    }

    static Plans parse(InputStream json) {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode root = mapper.readTree(json);
        JsonNode list = root.path("plans");
        if (!list.isArray() || list.isEmpty()) {
            throw new IllegalStateException("plans.json: 'plans' must be a non-empty array");
        }
        Map<String, Plan> byId = new LinkedHashMap<>();
        for (JsonNode node : list) {
            Set<String> keys = new TreeSet<>(node.propertyNames());
            if (!keys.equals(new TreeSet<>(FIELDS))) {
                Set<String> missing = new TreeSet<>(FIELDS);
                missing.removeAll(keys);
                Set<String> unknown = new TreeSet<>(keys);
                unknown.removeAll(FIELDS);
                throw new IllegalStateException("plans.json: plan " + node.path("id").asString("?")
                        + " missing " + missing + ", unknown " + unknown);
            }
            Plan plan = mapper.treeToValue(node, Plan.class);
            validate(plan);
            if (byId.putIfAbsent(plan.id(), plan) != null) {
                throw new IllegalStateException("plans.json: duplicate plan id " + plan.id());
            }
        }
        return new Plans(Map.copyOf(byId));
    }

    private static void validate(Plan p) {
        if (p.id() == null || p.id().isBlank()) {
            throw new IllegalStateException("plans.json: plan without id");
        }
        if (!SCAN_FREQUENCIES.contains(p.scanFrequency())) {
            throw new IllegalStateException("plans.json: plan " + p.id() + " has unknown scanFrequency " + p.scanFrequency());
        }
        List<Integer> numbers = new ArrayList<>(List.of(p.engines(), p.languages()));
        for (Integer n : new Integer[] {p.priceChfMonthly(), p.domains(), p.prompts(), p.keyPrompts(), p.competitorsPerDomain(),
                p.artifactsPerMonth(), p.seats(), p.historyMonths(), p.consultingMinutesPerMonth(),
                p.recommendationsVisible()}) {
            if (n != null) {
                numbers.add(n);
            }
        }
        if (numbers.stream().anyMatch(n -> n < 0)) {
            throw new IllegalStateException("plans.json: plan " + p.id() + " has a negative limit");
        }
    }

    public Optional<Plan> find(String planId) {
        return Optional.ofNullable(byId.get(planId));
    }

    /** Ids of the plans with this scan frequency ({@code once} or {@code weekly}), in file order. */
    public List<String> idsWithScanFrequency(String frequency) {
        return byId.values().stream().filter(p -> frequency.equals(p.scanFrequency())).map(Plan::id).toList();
    }

    /** Ids of the {@code weekly} plans with key prompts (scan-engine REQ-25). */
    public List<String> idsWithKeyPrompts() {
        return idsWithScanFrequency("weekly").stream()
                .filter(id -> get(id).keyPrompts() == null || get(id).keyPrompts() > 0).toList();
    }

    /** The plan for {@code planId}; an unknown id is a configuration error, not a user error. */
    public Plan get(String planId) {
        return find(planId).orElseThrow(() -> new IllegalStateException("Unknown plan id: " + planId));
    }

    /** Reject with {@link PlanLimitExceededException} when the account would own more domains than allowed (REQ-12). */
    public void requireDomains(String planId, int domainsAfterCreate) {
        require(planId, "domains", get(planId).domains(), domainsAfterCreate);
    }

    /** Reject when a project would measure more languages than allowed (REQ-13). */
    public void requireLanguages(String planId, int languages) {
        require(planId, "languages", get(planId).languages(), languages);
    }

    /** Reject when the account would measure more prompts (each prompt is one language) than allowed. */
    public void requirePrompts(String planId, int promptsAfterCreate) {
        require(planId, "prompts", get(planId).prompts(), promptsAfterCreate);
    }

    /** Reject when the account would mark more key prompts than allowed (scan-engine REQ-24). */
    public void requireKeyPrompts(String planId, int keyPromptsAfterMark) {
        require(planId, "keyPrompts", get(planId).keyPrompts(), keyPromptsAfterMark);
    }

    /** Reject when a project would track more competitors than allowed (extraction-analysis REQ-2). */
    public void requireCompetitors(String planId, int competitorsAfterCreate) {
        require(planId, "competitorsPerDomain", get(planId).competitorsPerDomain(), competitorsAfterCreate);
    }

    /** Whether the plan allows any artifacts, and so whether its projects are indexed (artifacts REQ-1). */
    public boolean allowsArtifacts(String planId) {
        Integer allowed = get(planId).artifactsPerMonth();
        return allowed == null || allowed > 0;
    }

    /** Ids of the plans for which {@link #allowsArtifacts} holds. */
    public List<String> idsAllowingArtifacts() {
        return byId.keySet().stream().filter(this::allowsArtifacts).sorted().toList();
    }

    /** Reject when the account would generate more artifacts this month than allowed (artifacts REQ-17). */
    public void requireArtifacts(String planId, int artifactsThisMonthAfterCreate) {
        require(planId, "artifactsPerMonth", get(planId).artifactsPerMonth(), artifactsThisMonthAfterCreate);
    }

    private static void require(String planId, String limit, Integer allowed, int requested) {
        if (!Plan.within(allowed, requested)) {
            throw new PlanLimitExceededException(planId, limit, allowed);
        }
    }
}
