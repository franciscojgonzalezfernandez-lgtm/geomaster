package com.geomaster.core.onboarding;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.accounts.DomainNames;
import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.brands.Brand;
import com.geomaster.core.brands.BrandNormalizer;
import com.geomaster.core.brands.BrandService;
import com.geomaster.core.plans.PlanLimitExceededException;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Suggests competitors for a project within the plan's free {@code competitorsPerDomain} slots
 * (onboarding-agent REQ-19, FR-ONB-02). Nothing is stored here: the user edits the proposals and
 * adds the ones they accept through {@link BrandService}, which enforces the limit again.
 */
@Service
public class CompetitorSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(CompetitorSuggestionService.class);
    private static final String PURPOSE = "competitor_suggestions";
    /** Bounds one call's size; not a plan limit, which always comes from {@code plans.json}. */
    static final int MAX_PER_CALL = 15;

    public record Suggestions(boolean siteRead, List<PromptSuggester.Competitor> suggestions) {}

    private final ProjectService projects;
    private final AccountRepository accounts;
    private final Plans plans;
    private final BrandService brands;
    private final ProfileRepository profiles;
    private final ObjectProvider<PromptSuggester> suggester;
    private final SiteReader siteReader;
    private final OnboardingCallRepository calls;

    public CompetitorSuggestionService(ProjectService projects, AccountRepository accounts, Plans plans, BrandService brands,
                                       ProfileRepository profiles, ObjectProvider<PromptSuggester> suggester,
                                       SiteReader siteReader, OnboardingCallRepository calls) {
        this.projects = projects;
        this.accounts = accounts;
        this.plans = plans;
        this.brands = brands;
        this.profiles = profiles;
        this.suggester = suggester;
        this.siteReader = siteReader;
        this.calls = calls;
    }

    /** Not transactional: the model call takes seconds. An empty list means the model knows no competitor for sure. */
    public Suggestions suggest(UUID projectId) {
        ProjectService.ProjectView view = projects.get(projectId); // membership + 404 (REQ-12)
        String planId = accounts.findForMember(TenantContext.accountId(), TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account")).planId();
        BrandService.ProjectBrands current = brands.list(projectId);
        Integer limit = plans.get(planId).competitorsPerDomain();
        int slots = limit == null ? MAX_PER_CALL : limit - current.competitors().size();
        if (slots <= 0) {
            throw new PlanLimitExceededException(planId, "competitorsPerDomain", limit); // no LLM call
        }
        PromptSuggester s = suggester.getIfAvailable();
        if (s == null || view.languages().isEmpty()) {
            throw new SuggestionsUnavailableException("competitor suggestions are not available");
        }

        String locale = view.languages().getFirst();
        String domain = view.project().domain();
        PromptSuggester.Profile confirmed = profiles.find(projectId).filter(p -> p.confirmedAt() != null)
                .map(ProfileRepository.Stored::profile).orElse(null); // REQ-18: an unconfirmed guess is not used
        List<Brand> tracked = new ArrayList<>(List.of(current.own()));
        tracked.addAll(current.competitors());
        int count = Math.min(slots, MAX_PER_CALL);
        SiteReader.Page page = siteReader.read(domain);
        long started = System.nanoTime();
        try {
            PromptSuggester.CompetitorsResult r = s.suggestCompetitors(new PromptSuggester.CompetitorsRequest(locale, domain,
                    view.project().country(), view.project().region(), page.text(), confirmed,
                    tracked.stream().map(Brand::name).toList(), count));
            calls.record(OnboardingCallRepository.Call.of(PURPOSE, projectId, locale, s, r.call(), r.cost(), "ok", 0));
            return new Suggestions(page.read(), keep(r.competitors(), keys(tracked, domain), count));
        } catch (SuggestionException e) {
            calls.record(OnboardingCallRepository.Call.of(PURPOSE, projectId, locale, s, e.call(), e.cost(), e.outcome(),
                    (System.nanoTime() - started) / 1_000_000));
            log.warn("competitor suggestions failed for project {}: {} ({})", projectId, e.outcome(), e.getMessage());
            throw new SuggestionsUnavailableException("competitor suggestions failed");
        }
    }

    /** Every matching key already in use, so a proposal can always be added as it is (extraction-analysis REQ-2). */
    private static Set<String> keys(List<Brand> tracked, String domain) {
        Set<String> keys = new HashSet<>(Set.of(BrandNormalizer.domain(domain)));
        for (Brand b : tracked) {
            keys.add(BrandNormalizer.name(b.name()));
            b.aliases().forEach(a -> keys.add(a.normalized()));
        }
        return keys;
    }

    /** At most {@code count}, none matching a tracked brand or an earlier proposal; a malformed domain is left out. */
    static List<PromptSuggester.Competitor> keep(List<PromptSuggester.Competitor> candidates, Set<String> taken, int count) {
        List<PromptSuggester.Competitor> out = new ArrayList<>();
        for (PromptSuggester.Competitor c : candidates) {
            if (out.size() == count) {
                break;
            }
            String domain = domain(c.domain());
            Set<String> own = new HashSet<>(Set.of(BrandNormalizer.name(c.name())));
            if (domain != null) {
                own.add(BrandNormalizer.domain(domain));
            }
            if (own.contains("") || own.stream().anyMatch(taken::contains)) {
                continue;
            }
            taken.addAll(own);
            out.add(new PromptSuggester.Competitor(c.name(), domain));
        }
        return List.copyOf(out);
    }

    private static String domain(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return DomainNames.normalise(raw);
        } catch (InvalidInputException e) {
            return null;
        }
    }
}
