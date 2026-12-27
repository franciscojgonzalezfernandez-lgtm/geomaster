package com.geomaster.core.prompts;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Hand-entered prompts within the plan's `prompts` limit (scan-engine REQ-1, REQ-2). */
@Service
public class PromptService {

    /** The six intent topics of FR-ONB-03. */
    static final Set<String> TOPICS = Set.of("reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison");
    static final int MAX_TEXT = 2000;
    /** Request size sanity cap for a batch; the plan's `prompts` limit is checked separately. */
    static final int MAX_BATCH = 1000;

    /** One prompt of a batch, as sent. */
    public record NewPrompt(String locale, String topic, String text) {}

    /** {@code skipped} prompts duplicated an active prompt of the project (onboarding-agent REQ-14). */
    public record BatchResult(List<Prompt> created, int skipped) {}

    private final PromptRepository prompts;
    private final ProjectService projects;
    private final AccountRepository accounts;
    private final Plans plans;

    public PromptService(PromptRepository prompts, ProjectService projects, AccountRepository accounts, Plans plans) {
        this.prompts = prompts;
        this.projects = projects;
        this.accounts = accounts;
        this.plans = plans;
    }

    @Transactional
    public Prompt create(UUID projectId, String rawLocale, String rawTopic, String rawText) {
        ProjectService.ProjectView project = projects.get(projectId); // membership + 404 (REQ-7)
        String locale = rawLocale == null ? "" : rawLocale.trim().toLowerCase(Locale.ROOT);
        if (!project.languages().contains(locale)) {
            throw new InvalidInputException("locale", "locale must be one of the project's languages " + project.languages());
        }
        String topic = topic(rawTopic);
        String text = text(rawText);
        // Lock the account so two concurrent adds cannot overshoot the limit together.
        var account = accounts.lockForMember(TenantContext.accountId(), TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account"));
        plans.requirePrompts(account.planId(), prompts.countActiveForAccount() + 1);
        return prompts.create(projectId, locale, topic, text);
    }

    /**
     * Accept a set of prompts, e.g. reviewed suggestions (onboarding-agent REQ-13, REQ-14): every item is
     * validated like {@link #create}, duplicates of active prompts (or of each other) are skipped, the
     * plan limit is checked once for the whole set, and all are created or none.
     */
    @Transactional
    public BatchResult createAll(UUID projectId, List<NewPrompt> raw) {
        ProjectService.ProjectView project = projects.get(projectId);
        if (raw == null || raw.isEmpty() || raw.size() > MAX_BATCH) {
            throw new InvalidInputException("prompts", "prompts must hold 1.." + MAX_BATCH + " items");
        }
        List<NewPrompt> valid = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            NewPrompt p = raw.get(i) == null ? new NewPrompt(null, null, null) : raw.get(i);
            String locale = p.locale() == null ? "" : p.locale().trim().toLowerCase(Locale.ROOT);
            if (!project.languages().contains(locale)) {
                throw new InvalidInputException("locale", "prompts[" + i + "]: locale must be one of " + project.languages());
            }
            valid.add(new NewPrompt(locale, topic(p.topic()), text(p.text())));
        }
        var account = accounts.lockForMember(TenantContext.accountId(), TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account"));
        Set<String> seen = new HashSet<>();
        prompts.listActive(projectId).forEach(p -> seen.add(identity(p.locale(), p.text())));
        List<NewPrompt> fresh = valid.stream().filter(p -> seen.add(identity(p.locale(), p.text()))).toList();
        if (!fresh.isEmpty()) {
            plans.requirePrompts(account.planId(), prompts.countActiveForAccount() + fresh.size());
        }
        List<Prompt> created = fresh.stream().map(p -> prompts.create(projectId, p.locale(), p.topic(), p.text())).toList();
        return new BatchResult(created, valid.size() - fresh.size());
    }

    /** Case- and whitespace-insensitive identity of a prompt within one language. */
    private static String identity(String locale, String text) {
        return locale + ":" + text.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    public List<Prompt> list(UUID projectId) {
        projects.get(projectId);
        return prompts.listActive(projectId);
    }

    @Transactional
    public Prompt update(UUID projectId, UUID promptId, String rawTopic, String rawText, Boolean key) {
        projects.get(projectId);
        // The account first, as a starting scan does: it holds that lock while it references prompts.
        var account = Boolean.TRUE.equals(key)
                ? accounts.lockForMember(TenantContext.accountId(), TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"))
                : null;
        Prompt current = prompts.lock(projectId, promptId).orElseThrow(() -> new NotFoundException("prompt"));
        if (rawText != null) {
            String text = text(rawText);
            if (!text.equals(current.text())) {
                prompts.newVersion(promptId, current.currentVersion() + 1, text);
            }
        }
        if (rawTopic != null) {
            prompts.setTopic(promptId, topic(rawTopic));
        }
        if (key != null && key != current.key()) {
            if (key) {
                plans.requireKeyPrompts(account.planId(), prompts.countKeyForAccount() + 1);
            }
            prompts.setKey(promptId, key);
        }
        return prompts.find(projectId, promptId).orElseThrow();
    }

    @Transactional
    public void delete(UUID projectId, UUID promptId) {
        projects.get(projectId);
        prompts.lock(projectId, promptId).orElseThrow(() -> new NotFoundException("prompt"));
        prompts.softDelete(promptId);
    }

    private static String topic(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!TOPICS.contains(v)) {
            throw new InvalidInputException("topic", "topic must be one of " + TOPICS);
        }
        return v;
    }

    private static String text(String raw) {
        String v = raw == null ? "" : raw.strip();
        if (v.isEmpty() || v.length() > MAX_TEXT) {
            throw new InvalidInputException("text", "text must be 1.." + MAX_TEXT + " characters");
        }
        return v;
    }
}
