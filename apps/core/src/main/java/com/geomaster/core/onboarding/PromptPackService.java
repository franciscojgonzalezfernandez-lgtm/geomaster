package com.geomaster.core.onboarding;

import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.PlanLimitExceededException;
import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.prompts.PromptService;
import com.geomaster.core.scan.ScanRefusedException;
import com.geomaster.core.scan.ScanService;
import com.geomaster.core.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Suggest prompts" as one background pack (onboarding-agent REQ-24..REQ-27): suggest a set for the free
 * plan slots, store all of it, then start a scan. The request returns at once; the run's state lives in
 * {@code prompt_pack_run}, so leaving the page loses nothing. Each step's failure is recorded as an error
 * code the web app localizes; a scan still starts with the prompts the project already has.
 */
@Service
public class PromptPackService {

    private static final Logger log = LoggerFactory.getLogger(PromptPackService.class);

    private final PromptPackRepository runs;
    private final ProjectService projects;
    private final PromptSuggestionService suggestions;
    private final PromptService prompts;
    private final ScanService scans;
    private final boolean async;
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();

    public PromptPackService(PromptPackRepository runs, ProjectService projects, PromptSuggestionService suggestions,
                             PromptService prompts, ScanService scans,
                             @Value("${geomaster.prompt-pack.async:true}") boolean async) {
        this.runs = runs;
        this.projects = projects;
        this.suggestions = suggestions;
        this.prompts = prompts;
        this.scans = scans;
        this.async = async;
    }

    /** Start a pack, or return the one already running for the project (REQ-25). */
    public PromptPackRepository.Run start(UUID projectId) {
        projects.get(projectId); // membership + 404
        Optional<PromptPackRepository.Run> inserted = runs.insertRunning(projectId);
        if (inserted.isEmpty()) {
            return runs.latest(projectId).orElseThrow(() -> new IllegalStateException("running pack vanished"));
        }
        PromptPackRepository.Run run = inserted.get();
        TenantContext.Tenant tenant = TenantContext.current();
        Runnable job = () -> TenantContext.run(tenant, () -> execute(run.id(), projectId));
        if (async) {
            pool.submit(job);
        } else {
            job.run();
        }
        return async ? run : runs.latest(projectId).orElseThrow();
    }

    /** The project's latest pack, if any (REQ-26). */
    public Optional<PromptPackRepository.Run> latest(UUID projectId) {
        projects.get(projectId); // membership + 404
        return runs.latest(projectId);
    }

    void execute(UUID runId, UUID projectId) {
        int created = 0;
        String error = null;
        try {
            List<PromptService.NewPrompt> items = suggestions.suggest(projectId).suggestions().stream()
                    .map(x -> new PromptService.NewPrompt(x.locale(), x.topic(), x.text())).toList();
            created = prompts.createAll(projectId, items).created().size();
        } catch (PlanLimitExceededException e) {
            error = "prompts_limit"; // no free slot: analyse the prompts the project has
        } catch (SuggestionsUnavailableException e) {
            error = "suggestions_unavailable";
        } catch (RuntimeException e) {
            log.error("prompt pack {} failed while suggesting for project {}", runId, projectId, e);
            error = "error";
        }
        UUID scanId = null;
        try {
            scanId = scans.start(projectId).id();
        } catch (ScanRefusedException e) {
            error = error != null ? error : "scan_" + e.reason().name().toLowerCase(Locale.ROOT);
        } catch (NotFoundException e) {
            error = "error";
        } catch (RuntimeException e) {
            log.error("prompt pack {} could not start a scan for project {}", runId, projectId, e);
            error = error != null ? error : "error";
        }
        String status = scanId != null || (created > 0 && error == null) ? "done" : "failed";
        runs.finish(runId, status, created, scanId, error);
        log.info("prompt pack {} for project {}: {} ({} prompts, scan {}, error {})", runId, projectId, status, created, scanId, error);
    }

    @EventListener(ApplicationReadyEvent.class)
    void failInterrupted() {
        int n = runs.failInterrupted();
        if (n > 0) {
            log.warn("{} prompt pack run(s) interrupted by a restart marked failed", n);
        }
    }
}
