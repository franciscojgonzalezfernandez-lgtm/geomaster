package com.geomaster.core.artifacts;

import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.artifacts.ArtifactRefusedException.Kind;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactDetail;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactList;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactSource;
import com.geomaster.core.artifacts.ArtifactViews.ArtifactSummary;
import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.plans.Plan;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.recommendations.RecommendationReadRepository;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Artifacts API (artifacts REQ-15, REQ-17..REQ-21): request one, list a recommendation's, view, edit
 * and regenerate. A request only stores a {@code generating} row; {@link ArtifactWorker} writes it.
 * Account-scoped: anything outside the caller's account is 404 (REQ-20).
 */
@Service
public class ArtifactService {

    static final int MAX_EDIT_CHARS = 64_000;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};
    private static final TypeReference<List<ArtifactSource>> SOURCES = new TypeReference<>() {};

    private final ArtifactRepository artifacts;
    private final RecommendationReadRepository recommendations;
    private final AccountRepository accounts;
    private final Plans plans;
    private final BudgetGuard budget;
    private final ArtifactProperties props;
    private final TransactionTemplate tx;
    private final WorkSignal signal;

    public ArtifactService(ArtifactRepository artifacts, RecommendationReadRepository recommendations,
                           AccountRepository accounts, Plans plans, BudgetGuard budget, ArtifactProperties props,
                           PlatformTransactionManager txManager, WorkSignal signal) {
        this.signal = signal;
        this.artifacts = artifacts;
        this.recommendations = recommendations;
        this.accounts = accounts;
        this.plans = plans;
        this.budget = budget;
        this.props = props;
        this.tx = new TransactionTemplate(txManager);
    }

    public ArtifactSummary create(UUID projectId, UUID recommendationId, String typeId) {
        UUID account = TenantContext.accountId();
        Plan plan = plan(account);
        var rec = recommendation(account, projectId, recommendationId);
        ArtifactType type = ArtifactType.of(typeId == null ? "" : typeId)
                .orElseThrow(() -> new InvalidInputException("type", "type must be one of [brief, faq, schema]"));
        return start(account, plan, projectId, rec, type);
    }

    public ArtifactSummary regenerate(UUID projectId, UUID artifactId) {
        UUID account = TenantContext.accountId();
        Plan plan = plan(account);
        ArtifactRepository.Stored a = stored(account, projectId, artifactId);
        var rec = recommendation(account, projectId, a.recommendationId());
        return start(account, plan, projectId, rec, ArtifactType.of(a.type()).orElseThrow());
    }

    private ArtifactSummary start(UUID account, Plan plan, UUID projectId, RecommendationReadRepository.Stored rec,
                                  ArtifactType type) {
        if (!props.enabled()) {
            throw new ArtifactRefusedException(Kind.DISABLED, "Artifact generation is switched off");
        }
        if (!ArtifactType.allowedFor(rec.type()).contains(type)) {
            throw new ArtifactRefusedException(Kind.TYPE_NOT_ALLOWED,
                    "A " + rec.type() + " recommendation does not offer a " + type.id());
        }
        if (!budget.allowArtifact(account).allowed()) {
            throw new ArtifactRefusedException(Kind.BUDGET_PAUSED, "Artifact generation is paused");
        }
        UUID id;
        try {
            id = tx.execute(st -> {
                artifacts.lockAccount(account);
                if (artifacts.generating(account, rec.id(), type.id())) {
                    throw new ArtifactRefusedException(Kind.ALREADY_GENERATING, "This artifact is already being written");
                }
                Integer allowed = plan.artifactsPerMonth();
                if (allowed != null && artifacts.usedThisMonth(account) >= allowed) {
                    throw new ArtifactRefusedException(Kind.LIMIT,
                            "Plan '" + plan.id() + "' allows " + allowed + " artifacts a month");
                }
                return artifacts.insert(account, projectId, rec.id(), type.id(), rec.locale());
            });
        } catch (DuplicateKeyException e) {
            throw new ArtifactRefusedException(Kind.ALREADY_GENERATING, "This artifact is already being written");
        }
        signal.wake(WorkSignal.ARTIFACT); // committed: the worker starts it now (idle-database REQ-4)
        return summary(stored(account, projectId, id));
    }

    public ArtifactList list(UUID projectId, UUID recommendationId) {
        UUID account = TenantContext.accountId();
        Plan plan = plan(account);
        var rec = recommendation(account, projectId, recommendationId);
        List<ArtifactSummary> items = artifacts.list(account, projectId, rec.id()).stream()
                .map(ArtifactService::summary).toList();
        Integer allowed = plan.artifactsPerMonth();
        Integer remaining = allowed == null ? null : Math.max(0, allowed - artifacts.usedThisMonth(account));
        List<String> types = ArtifactType.allowedFor(rec.type()).stream().sorted().map(ArtifactType::id).toList();
        return new ArtifactList(items, types, allowed, remaining);
    }

    public ArtifactDetail get(UUID projectId, UUID artifactId) {
        UUID account = TenantContext.accountId();
        project(account, projectId);
        return detail(stored(account, projectId, artifactId));
    }

    public ArtifactDetail edit(UUID projectId, UUID artifactId, Map<String, Object> editedContent) {
        UUID account = TenantContext.accountId();
        project(account, projectId);
        stored(account, projectId, artifactId);
        String json = editedContent == null ? null : JSON.writeValueAsString(editedContent);
        if (json != null && json.length() > MAX_EDIT_CHARS) {
            throw new InvalidInputException("editedContent", "editedContent must be at most " + MAX_EDIT_CHARS + " characters");
        }
        if (!artifacts.edit(account, projectId, artifactId, json)) {
            throw new ArtifactRefusedException(Kind.NOT_READY, "Only a ready artifact can be edited");
        }
        return detail(stored(account, projectId, artifactId));
    }

    private Plan plan(UUID account) {
        return plans.get(accounts.findForMember(account, TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account")).planId());
    }

    private void project(UUID account, UUID projectId) {
        if (!recommendations.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
    }

    private RecommendationReadRepository.Stored recommendation(UUID account, UUID projectId, UUID id) {
        project(account, projectId);
        return recommendations.get(account, projectId, id).orElseThrow(() -> new NotFoundException("recommendation"));
    }

    private ArtifactRepository.Stored stored(UUID account, UUID projectId, UUID id) {
        return artifacts.get(account, projectId, id).orElseThrow(() -> new NotFoundException("artifact"));
    }

    static ArtifactSummary summary(ArtifactRepository.Stored a) {
        return new ArtifactSummary(a.id(), a.recommendationId(), a.type(), a.locale(), a.version(), a.status(),
                a.reason(), a.editedContent() != null, a.createdAt(), a.finishedAt());
    }

    static ArtifactDetail detail(ArtifactRepository.Stored a) {
        return new ArtifactDetail(summary(a), object(a.content()), object(a.editedContent()),
                JSON.readValue(a.sources(), SOURCES), a.model(), a.costChf());
    }

    private static Map<String, Object> object(String json) {
        return json == null ? null : JSON.readValue(json, OBJECT);
    }
}
