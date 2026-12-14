package com.geomaster.core.onboarding;

import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.api.InvalidInputException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * The business profile a project's suggestions are based on (onboarding-agent REQ-18, FR-ONB-01): inferred
 * once from the home page, then confirmed or corrected by the user. A stored profile is returned without
 * another model call, so a reload costs nothing.
 */
@Service
public class ProfileService {

    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);

    private final ProjectService projects;
    private final ProfileRepository profiles;
    private final ObjectProvider<PromptSuggester> suggester;
    private final SiteReader siteReader;
    private final OnboardingCallRepository calls;

    public ProfileService(ProjectService projects, ProfileRepository profiles, ObjectProvider<PromptSuggester> suggester,
                          SiteReader siteReader, OnboardingCallRepository calls) {
        this.projects = projects;
        this.profiles = profiles;
        this.suggester = suggester;
        this.siteReader = siteReader;
        this.calls = calls;
    }

    public Optional<ProfileRepository.Stored> get(UUID projectId) {
        projects.get(projectId); // membership + 404
        return profiles.find(projectId);
    }

    /** The stored profile, or a new one inferred from the site. Not transactional: the model call takes seconds. */
    public ProfileRepository.Stored infer(UUID projectId) {
        ProjectService.ProjectView view = projects.get(projectId); // membership + 404
        Optional<ProfileRepository.Stored> stored = profiles.find(projectId);
        if (stored.isPresent()) {
            return stored.get();
        }
        PromptSuggester s = suggester.getIfAvailable();
        if (s == null || view.languages().isEmpty()) {
            throw new SuggestionsUnavailableException("profile inference is not available");
        }
        String locale = view.languages().getFirst();
        SiteReader.Page page = siteReader.read(view.project().domain());
        long started = System.nanoTime();
        try {
            PromptSuggester.ProfileResult r = s.inferProfile(locale, view.project().domain(), view.project().country(),
                    view.project().region(), page.text());
            calls.record(OnboardingCallRepository.Call.of("profile_inference", projectId, locale, s, r.call(), r.cost(), "ok", 0));
            profiles.insertInferred(projectId, r.profile(), page.read());
        } catch (SuggestionException e) {
            calls.record(OnboardingCallRepository.Call.of("profile_inference", projectId, locale, s, e.call(), e.cost(),
                    e.outcome(), (System.nanoTime() - started) / 1_000_000));
            log.warn("profile inference failed for project {}: {} ({})", projectId, e.outcome(), e.getMessage());
            throw new SuggestionsUnavailableException("profile inference failed");
        }
        return profiles.find(projectId).orElseThrow();
    }

    /** Store what the user confirmed or corrected; works without a prior inference. */
    public ProfileRepository.Stored confirm(UUID projectId, String brand, String category, String offering, String location) {
        projects.get(projectId); // membership + 404
        return profiles.confirm(projectId, new PromptSuggester.Profile(required("brand", brand),
                required("category", category), line("offering", offering), line("location", location)));
    }

    private static String required(String field, String raw) {
        String s = line(field, raw);
        if (s.isEmpty()) {
            throw new InvalidInputException(field, field + " is required");
        }
        return s;
    }

    /** One line, so that a field cannot add lines of its own to the suggestion instruction. */
    private static String line(String field, String raw) {
        String s = raw == null ? "" : raw.replaceAll("[\\s\\p{Cntrl}\\u2028\\u2029]+", " ").strip();
        if (s.length() > PromptSuggester.MAX_PROFILE_FIELD) {
            throw new InvalidInputException(field, field + " must be at most " + PromptSuggester.MAX_PROFILE_FIELD + " characters");
        }
        return s;
    }
}
