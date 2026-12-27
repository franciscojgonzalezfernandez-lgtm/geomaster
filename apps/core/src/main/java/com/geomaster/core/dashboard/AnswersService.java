package com.geomaster.core.dashboard;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.score.ScoreReadRepository;
import com.geomaster.core.score.ScoreSummaryService;
import com.geomaster.core.score.ScoreWindow;
import com.geomaster.core.score.WindowLoader;
import com.geomaster.core.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The literal answers behind every dashboard figure (dashboard REQ-1..REQ-3, REQ-8). Without a
 * {@code scanId} it lists the answers of the same window the score summary uses.
 */
@Service
public class AnswersService {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 100;
    private static final Logger log = LoggerFactory.getLogger(AnswersService.class);

    /** Request filters as received; ids are already parsed by Spring. */
    public record Filters(UUID scanId, String engine, String locale, String topic, UUID promptId, Boolean mentioned,
                          UUID brandId, String cursor, Integer limit) {
    }

    private final AccountRepository accounts;
    private final ScoreReadRepository projects;
    private final WindowLoader windows;
    private final AnswersRepository answers;

    public AnswersService(AccountRepository accounts, ScoreReadRepository projects, WindowLoader windows,
                          AnswersRepository answers) {
        this.accounts = accounts;
        this.projects = projects;
        this.windows = windows;
        this.answers = answers;
    }

    public AnswerView.AnswerPage list(UUID projectId, Filters f) {
        UUID account = member();
        String engine = check("engine", f.engine(), ScoreSummaryService.ENGINES);
        String locale = check("locale", f.locale(), ScoreSummaryService.LOCALES);
        String topic = check("topic", f.topic(), ScoreSummaryService.TOPICS);
        int limit = f.limit() == null ? DEFAULT_LIMIT : f.limit();
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidInputException("limit", "limit must be between 1 and " + MAX_LIMIT);
        }
        AnswersRepository.Cursor after = decode(f.cursor());
        requireProject(account, projectId);

        UUID[] scans;
        if (f.scanId() != null) {
            if (!answers.scanInProject(account, projectId, f.scanId())) {
                throw new NotFoundException("scan");
            }
            scans = new UUID[] {f.scanId()};
        } else {
            Optional<ScoreWindow> window = windows.latestAnalysedScan(account, projectId)
                    .flatMap(end -> windows.endingAt(account, end));
            if (window.isEmpty()) {
                return new AnswerView.AnswerPage(List.of(), null);
            }
            // One prompt's list matches its figures in the Prompts view, key runs included (scan-engine REQ-27).
            scans = f.promptId() != null ? windows.withKeyRuns(window.get()) : window.get().scanIds();
        }

        List<AnswersRepository.Row> rows = answers.page(new AnswersRepository.Query(account, projectId, scans, null,
                engine, locale, topic, f.promptId(), f.mentioned(), f.brandId(), after, limit + 1));
        boolean more = rows.size() > limit;
        List<AnswersRepository.Row> page = more ? rows.subList(0, limit) : rows;
        page.forEach(AnswersService::warnIfSuggestionsMissing);
        String next = more ? encode(page.getLast()) : null;
        return new AnswerView.AnswerPage(page.stream().map(AnswersRepository.Row::answer).toList(), next);
    }

    public AnswerView one(UUID projectId, UUID unitId) {
        UUID account = member();
        requireProject(account, projectId);
        List<AnswersRepository.Row> rows = answers.page(new AnswersRepository.Query(account, projectId, null, unitId,
                null, null, null, null, null, null, null, 1));
        if (rows.isEmpty()) {
            throw new NotFoundException("answer");
        }
        warnIfSuggestionsMissing(rows.getFirst());
        return rows.getFirst().answer();
    }

    private UUID member() {
        UUID account = TenantContext.accountId();
        accounts.findForMember(account, TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"));
        return account;
    }

    private void requireProject(UUID account, UUID projectId) {
        if (!projects.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
    }

    /** REQ-3: the answer is still shown, but Google's display requirement was not met; ops should know. */
    private static void warnIfSuggestionsMissing(AnswersRepository.Row r) {
        if (r.answer().searchSuggestionsMissing()) {
            log.warn("Gemini answer used search but has no search suggestions: llm_call {}", r.llmCallId());
        }
    }

    private static String check(String field, String value, Set<String> allowed) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!allowed.contains(value)) {
            throw new InvalidInputException(field, field + " must be one of " + allowed.stream().sorted().toList());
        }
        return value;
    }

    static String encode(AnswersRepository.Row last) {
        Instant at = last.scanCreatedAt().toInstant();
        String raw = at.getEpochSecond() + "." + at.getNano() + "." + last.answer().unitId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static AnswersRepository.Cursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\.", 3);
            Instant at = Instant.ofEpochSecond(Long.parseLong(parts[0]), Long.parseLong(parts[1]));
            return new AnswersRepository.Cursor(OffsetDateTime.ofInstant(at, ZoneOffset.UTC), UUID.fromString(parts[2]));
        } catch (RuntimeException e) {
            throw new InvalidInputException("cursor", "cursor is not valid");
        }
    }
}
