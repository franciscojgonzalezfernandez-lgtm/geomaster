package com.geomaster.core.onboarding;

import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Prompt suggestions and batch accept over a real Postgres with a scripted model (onboarding-agent T1, T2). */
@Import(PromptSuggestionsApiTest.Fakes.class)
@TestPropertySource(properties = {
        "geomaster.providers.real-adapters=false",
        "geomaster.scan.worker.enabled=false",
        "geomaster.providers.engines.openai.enabled=true",
        "geomaster.providers.engines.openai.model=test-openai",
        "geomaster.suggestions.max-per-language=12",
        "geomaster.prompt-pack.async=false",
        "geomaster.suggestions.prices.version=test",
        "geomaster.suggestions.prices.input-per-million-usd=2",
        "geomaster.suggestions.prices.output-per-million-usd=10",
        "geomaster.suggestions.prices.per-thousand-searches-usd=0"})
class PromptSuggestionsApiTest extends ApiTestSupport {

    static final AtomicInteger CALLS = new AtomicInteger();
    static final List<StructuredRequest> REQUESTS = new ArrayList<>();
    static volatile Function<StructuredRequest, StructuredResult> behaviour = PromptSuggestionsApiTest::scripted;
    static final Pattern LANGUAGE = Pattern.compile("Language: \\w+ \\((\\w\\w)\\)");
    static final Pattern QUOTA = Pattern.compile("(\\w+) (\\d+)");

    /** Answers exactly what the instruction asks, plus noise the service must filter. */
    static StructuredResult scripted(StructuredRequest r) {
        if (r.instruction().contains("competitors.")) { // T6
            return profileJson(competitors, r);
        }
        if (!r.instruction().contains("per topic:")) { // profile inference (T5)
            return profileJson("{\"brand\":\"Ride\",\"category\":\"Snowboard school\",\"offering\":\"Lessons\",\"location\":\"Flumserberg\"}", r);
        }
        Matcher lang = LANGUAGE.matcher(r.instruction());
        assertTrue(lang.find());
        String locale = lang.group(1);
        String quotas = r.instruction().replaceAll("(?s).*per topic: ([^.]*)\\..*", "$1");
        StringBuilder items = new StringBuilder();
        Matcher q = QUOTA.matcher(quotas);
        while (q.find()) {
            for (int i = 0; i <= Integer.parseInt(q.group(2)); i++) { // one over quota per topic
                items.append("{\"topic\":\"").append(q.group(1)).append("\",\"text\":\"")
                        .append(locale).append(' ').append(q.group(1)).append(" question ").append(i).append("\"},");
            }
        }
        items.append("{\"topic\":\"reviews\",\"text\":\"BESTE   snowboardschule?\"},"); // duplicate of an existing prompt
        items.append("{\"topic\":\"gossip\",\"text\":\"dropped\"}");
        String json = "{\"profile\":{\"brand\":\"Ride\",\"category\":\"Snowboard school\",\"offering\":\"Lessons\",\"location\":\"Flumserberg\"},"
                + "\"prompts\":[" + items + "]}";
        return new StructuredResult(json, StructuredResult.END_TURN, r.model(), r.model() + "-20261101", 3000, 1500, Duration.ofMillis(7));
    }

    static volatile String competitors = "";

    static StructuredResult profileJson(String json, StructuredRequest r) {
        return new StructuredResult(json, StructuredResult.END_TURN, r.model(), r.model() + "-20261101", 2000, 80, Duration.ofMillis(5));
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        PromptSuggester testSuggester(SuggestionsProperties props, CostCalculator costs) {
            ProviderAdapter claude = new ProviderAdapter() {
                @Override
                public Engine engine() {
                    return Engine.CLAUDE;
                }

                @Override
                public ProviderAnswer answerWithSearch(AnswerRequest request) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public StructuredResult extractStructured(StructuredRequest request) {
                    CALLS.incrementAndGet();
                    synchronized (REQUESTS) {
                        REQUESTS.add(request);
                    }
                    return behaviour.apply(request);
                }
            };
            return new PromptSuggester(claude, props, costs);
        }

        @Bean
        @Primary
        SiteReader testSiteReader() {
            return new SiteReader(null, Duration.ofSeconds(1), null, null) {
                @Override
                public Page read(String domain) {
                    return new Page(true, "Ride Flumserberg: snowboard lessons for kids and adults in Flumserberg.");
                }
            };
        }
    }

    @BeforeEach
    void reset() {
        CALLS.set(0);
        synchronized (REQUESTS) {
            REQUESTS.clear();
        }
        behaviour = PromptSuggestionsApiTest::scripted;
    }

    UUID project(Session s, String plan, String languages) throws Exception {
        db.sql("UPDATE account SET plan_id = :p WHERE id = :a").param("p", plan).param("a", s.accountId()).update();
        return idOf(createProject(s, "{\"domain\":\"" + UUID.randomUUID() + ".ch\",\"languages\":" + languages + ",\"country\":\"CH\",\"region\":\"SG\"}")
                .andExpect(status().isCreated()));
    }

    ResultActions suggest(Session s, UUID project) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/prompt-suggestions").header("Authorization", s.token()));
    }

    ResultActions accept(Session s, UUID project, String json) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/prompts/batch").header("Authorization", s.token())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void suggestsPerLanguageWithinQuotasWithoutDuplicatesAndRecordsCost() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\",\"en\"]");
        accept(s, project, "{\"prompts\":[{\"locale\":\"de\",\"topic\":\"reviews\",\"text\":\"Beste Snowboardschule?\"}]}")
                .andExpect(status().isCreated());

        // Pro: 100 prompts − 1 used = 99 slots → 50 + 49, capped at max-per-language = 12 each.
        suggest(s, project)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteRead").value(true))
                .andExpect(jsonPath("$.profile.brand").value("Ride"))
                .andExpect(jsonPath("$.suggestions", hasSize(24)))
                .andExpect(jsonPath("$.suggestions[?(@.locale == 'de' && @.topic == 'reviews')]", hasSize(2)))
                .andExpect(jsonPath("$.suggestions[*].text", not(hasItem("BESTE   snowboardschule?"))))
                .andExpect(jsonPath("$.suggestions[*].topic", not(hasItem("gossip"))));

        assertEquals(2, CALLS.get());
        synchronized (REQUESTS) {
            StructuredRequest de = REQUESTS.stream().filter(r -> r.instruction().contains("(de)")).findFirst().orElseThrow();
            assertTrue(de.document().contains("snowboard lessons"));
            assertTrue(de.instruction().contains("- Beste Snowboardschule?"));
            assertEquals(PromptSuggester.SITE_DOCUMENT, de.documentTitle());
            assertEquals("claude-sonnet-5-5", de.model());
        }
        List<BigDecimal> costs = db.sql("SELECT cost_chf FROM onboarding_llm_call WHERE project_id = :p AND outcome = 'ok' AND account_id = :a")
                .param("p", project).param("a", s.accountId()).query(BigDecimal.class).list();
        assertEquals(2, costs.size());
        assertTrue(costs.stream().allMatch(c -> c.signum() > 0));
        // Nothing stored as a prompt (REQ-1).
        mvc.perform(get("/v1/projects/" + project + "/prompts").header("Authorization", s.token()))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void sizesToTheFreeSlotsOfThePlan() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        int max = plans.get("free").prompts();
        StringBuilder batch = new StringBuilder("{\"prompts\":[");
        for (int i = 0; i < max - 3; i++) {
            batch.append(i == 0 ? "" : ",").append("{\"locale\":\"de\",\"topic\":\"how_to\",\"text\":\"Frage ").append(i).append("\"}");
        }
        accept(s, project, batch.append("]}").toString()).andExpect(status().isCreated());
        suggest(s, project).andExpect(status().isOk()).andExpect(jsonPath("$.suggestions", hasSize(3)));
    }

    @Test
    void noFreeSlotIs422WithoutCallingTheModel() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        int max = plans.get("free").prompts();
        StringBuilder batch = new StringBuilder("{\"prompts\":[");
        for (int i = 0; i < max; i++) {
            batch.append(i == 0 ? "" : ",").append("{\"locale\":\"de\",\"topic\":\"how_to\",\"text\":\"Frage ").append(i).append("\"}");
        }
        accept(s, project, batch.append("]}").toString()).andExpect(status().isCreated());
        suggest(s, project)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.limit").value("prompts"))
                .andExpect(jsonPath("$.allowed").value(max));
        assertEquals(0, CALLS.get());
    }

    @Test
    void providerFailureIs503AndIsRecorded() throws Exception {
        behaviour = r -> {
            throw new ProviderException("HTTP 529: overloaded", true, null);
        };
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        suggest(s, project)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reason").value("suggestions_unavailable"));
        assertEquals(1, db.sql("SELECT count(*) FROM onboarding_llm_call WHERE project_id = :p AND outcome = 'error'")
                .param("p", project).query(Integer.class).single());
    }

    @Test
    void anotherAccountsProjectIs404() throws Exception {
        Session owner = signIn();
        Session other = signIn();
        UUID project = project(owner, "free", "[\"de\"]");
        suggest(other, project).andExpect(status().isNotFound());
        accept(other, project, "{\"prompts\":[{\"locale\":\"de\",\"topic\":\"pricing\",\"text\":\"x\"}]}").andExpect(status().isNotFound());
        assertEquals(0, CALLS.get());
    }

    @Test
    void batchIsAllOrNoneAndSkipsDuplicates() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        accept(s, project, """
                {"prompts":[{"locale":"de","topic":"pricing","text":"Was kostet ein Kurs?"},
                            {"locale":"de","topic":"pricing","text":"was  kostet ein kurs?"},
                            {"locale":"de","topic":"reviews","text":"Erfahrungen?"}]}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created", hasSize(2)))
                .andExpect(jsonPath("$.skipped").value(1));
        // One invalid item → nothing created.
        accept(s, project, """
                {"prompts":[{"locale":"de","topic":"how_to","text":"Neu"},{"locale":"fr","topic":"how_to","text":"Nouveau"}]}
                """)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("locale"));
        // Over the plan limit → nothing created.
        StringBuilder batch = new StringBuilder("{\"prompts\":[");
        for (int i = 0; i < plans.get("free").prompts(); i++) {
            batch.append(i == 0 ? "" : ",").append("{\"locale\":\"de\",\"topic\":\"how_to\",\"text\":\"Frage ").append(i).append("\"}");
        }
        accept(s, project, batch.append("]}").toString())
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.limit").value("prompts"));
        mvc.perform(get("/v1/projects/" + project + "/prompts").header("Authorization", s.token()))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    ResultActions scan(Session s, UUID project) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/scans").header("Authorization", s.token()));
    }

    int activePrompts(UUID project) {
        return db.sql("SELECT count(*) FROM prompt WHERE project_id = :p AND deleted_at IS NULL")
                .param("p", project).query(Integer.class).single();
    }

    @Test
    void scanWithoutPromptsSuggestsAndStoresThemFirst() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        scan(s, project).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("queued"));
        assertEquals(12, activePrompts(project)); // max-per-language caps the single language (REQ-21)
        assertEquals(1, CALLS.get());
        int units = db.sql("SELECT count(*) FROM scan_unit u JOIN scan c ON c.id = u.scan_id WHERE c.project_id = :p")
                .param("p", project).query(Integer.class).single();
        assertTrue(units >= 12);
    }

    @Test
    void scanWithPromptsNeverSuggests() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        accept(s, project, "{\"prompts\":[{\"locale\":\"de\",\"topic\":\"reviews\",\"text\":\"Meine Frage\"}]}")
                .andExpect(status().isCreated());
        scan(s, project).andExpect(status().isCreated());
        assertEquals(0, CALLS.get()); // REQ-23
        assertEquals(1, activePrompts(project));
    }

    @Test
    void scanWithoutPromptsIsRefusedWhenSuggestionsFail() throws Exception {
        behaviour = r -> {
            throw new ProviderException("HTTP 529: overloaded", true, null);
        };
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        scan(s, project).andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("no_prompts")); // REQ-22
        assertEquals(0, activePrompts(project));
    }

    ResultActions pack(Session s, UUID project) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/prompt-pack").header("Authorization", s.token()));
    }

    ResultActions latestPack(Session s, UUID project) throws Exception {
        return mvc.perform(get("/v1/projects/" + project + "/prompt-pack").header("Authorization", s.token()));
    }

    @Test
    void packSuggestsStoresAndStartsAScan() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        latestPack(s, project).andExpect(status().isOk()).andExpect(jsonPath("$.pack").doesNotExist());
        pack(s, project).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("done"))
                .andExpect(jsonPath("$.promptsCreated").value(12))
                .andExpect(jsonPath("$.scanId").isNotEmpty())
                .andExpect(jsonPath("$.error").doesNotExist());
        assertEquals(12, activePrompts(project)); // REQ-24
        latestPack(s, project).andExpect(jsonPath("$.pack.status").value("done"))
                .andExpect(jsonPath("$.pack.finishedAt").isNotEmpty());
    }

    @Test
    void packWithoutFreeSlotsStillAnalysesTheExistingPrompts() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < plans.get("free").prompts(); i++) {
            items.append(i == 0 ? "" : ",").append("{\"locale\":\"de\",\"topic\":\"reviews\",\"text\":\"Frage ").append(i).append("\"}");
        }
        accept(s, project, "{\"prompts\":[" + items + "]}").andExpect(status().isCreated());
        pack(s, project).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("done"))
                .andExpect(jsonPath("$.promptsCreated").value(0))
                .andExpect(jsonPath("$.error").value("prompts_limit"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());
        assertEquals(0, CALLS.get());
    }

    @Test
    void packFailureIsRecordedWithItsReason() throws Exception {
        behaviour = r -> {
            throw new ProviderException("HTTP 400: claude invalid_request_error", false, null);
        };
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        pack(s, project).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.error").value("suggestions_unavailable"));
        assertEquals(0, activePrompts(project)); // REQ-27: nothing half-stored
    }

    @Test
    void aSecondClickJoinsTheRunningPack() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        UUID running = db.sql("INSERT INTO prompt_pack_run (account_id, project_id) VALUES (:a, :p) RETURNING id")
                .param("a", s.accountId()).param("p", project).query(UUID.class).single();
        pack(s, project).andExpect(status().isAccepted()).andExpect(jsonPath("$.id").value(running.toString()))
                .andExpect(jsonPath("$.status").value("running"));
        assertEquals(0, CALLS.get()); // REQ-25
    }

    @Test
    void anotherAccountsPackIs404() throws Exception {
        Session owner = signIn();
        Session other = signIn();
        UUID project = project(owner, "pro", "[\"de\"]");
        pack(other, project).andExpect(status().isNotFound());
        latestPack(other, project).andExpect(status().isNotFound());
        assertEquals(0, CALLS.get());
    }

    ResultActions profile(Session s, UUID project) throws Exception {
        return mvc.perform(get("/v1/projects/" + project + "/profile").header("Authorization", s.token()));
    }

    ResultActions infer(Session s, UUID project) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/profile/inference").header("Authorization", s.token()));
    }

    ResultActions confirm(Session s, UUID project, String json) throws Exception {
        return mvc.perform(put("/v1/projects/" + project + "/profile").header("Authorization", s.token())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void profileIsInferredOnceAndItsCostRecorded() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        profile(s, project).andExpect(status().isOk()).andExpect(jsonPath("$.profile").doesNotExist());
        for (int i = 0; i < 2; i++) { // the second call returns the stored profile
            infer(s, project).andExpect(status().isOk())
                    .andExpect(jsonPath("$.category").value("Snowboard school"))
                    .andExpect(jsonPath("$.siteRead").value(true))
                    .andExpect(jsonPath("$.confirmed").value(false));
        }
        assertEquals(1, CALLS.get());
        assertEquals(1, db.sql("SELECT count(*) FROM onboarding_llm_call WHERE project_id = :p AND account_id = :a "
                        + "AND purpose = 'profile_inference' AND outcome = 'ok' AND cost_chf > 0")
                .param("p", project).param("a", s.accountId()).query(Integer.class).single());
        profile(s, project).andExpect(jsonPath("$.profile.brand").value("Ride"));
    }

    @Test
    void onlyAConfirmedProfileFeedsTheSuggestions() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        infer(s, project).andExpect(status().isOk());
        suggest(s, project).andExpect(status().isOk());
        assertTrue(REQUESTS.stream().noneMatch(r -> r.instruction().contains("confirmed by the owner")));

        confirm(s, project, "{\"brand\":\" Ride\\nFlumserberg \",\"category\":\"Snowboardschule\",\"location\":\"Flumserberg\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brand").value("Ride Flumserberg")) // one line
                .andExpect(jsonPath("$.offering").value(""))
                .andExpect(jsonPath("$.siteRead").value(true))
                .andExpect(jsonPath("$.confirmed").value(true));
        suggest(s, project).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.brand").value("Ride Flumserberg"));
        assertTrue(REQUESTS.getLast().instruction().contains("\"brand\":\"Ride Flumserberg\""));

        infer(s, project).andExpect(jsonPath("$.brand").value("Ride Flumserberg")); // never overwritten
    }

    @Test
    void failedInferenceIs503AndTheUserCanStillWriteTheProfile() throws Exception {
        behaviour = r -> profileJson("{\"brand\":\"\",\"category\":\" \",\"offering\":\"\",\"location\":\"\"}", r);
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        infer(s, project).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.reason").value("suggestions_unavailable"));
        assertEquals(1, db.sql("SELECT count(*) FROM onboarding_llm_call WHERE project_id = :p AND outcome = 'invalid' AND cost_chf > 0")
                .param("p", project).query(Integer.class).single());
        profile(s, project).andExpect(jsonPath("$.profile").doesNotExist());
        confirm(s, project, "{\"brand\":\"Ride\",\"category\":\"School\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.siteRead").value(false));
    }

    @Test
    void profileInputIsValidatedAndAccountScoped() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        confirm(s, project, "{\"brand\":\" \",\"category\":\"x\"}").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("brand"));
        confirm(s, project, "{\"brand\":\"x\",\"category\":\"x\",\"offering\":\"" + "a".repeat(201) + "\"}")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("offering"));
        Session other = signIn();
        profile(other, project).andExpect(status().isNotFound());
        infer(other, project).andExpect(status().isNotFound());
        confirm(other, project, "{\"brand\":\"x\",\"category\":\"x\"}").andExpect(status().isNotFound());
        assertEquals(0, CALLS.get());
    }

    ResultActions suggestCompetitors(Session s, UUID project) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/competitor-suggestions").header("Authorization", s.token()));
    }

    ResultActions addCompetitor(Session s, UUID project, String name) throws Exception {
        return mvc.perform(post("/v1/projects/" + project + "/brands").header("Authorization", s.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    @Test
    void competitorsAreNewCleanAndNotStored() throws Exception {
        Session s = signIn();
        UUID project = project(s, "pro", "[\"de\"]");
        String domain = db.sql("SELECT domain FROM project WHERE id = :p").param("p", project).query(String.class).single();
        addCompetitor(s, project, "Skischule Nord").andExpect(status().isCreated());
        confirm(s, project, "{\"brand\":\"Ride\",\"category\":\"Snowboardschule\"}").andExpect(status().isOk());
        competitors = """
                {"competitors":[
                  {"name":"Board Heroes","domain":"https://www.Board-Heroes.ch/kurse"},
                  {"name":"SKISCHULE  Nord AG","domain":""},
                  {"name":"Us","domain":"%s"},
                  {"name":"Board Heroes GmbH","domain":""},
                  {"name":"Heroes Shop","domain":"boardheroes.com"},
                  {"name":"Alpin\\nSchule","domain":"not a domain"},
                  {"name":"***","domain":""},
                  {"name":" ","domain":"x.ch"}]}
                """.formatted(domain);
        suggestCompetitors(s, project).andExpect(status().isOk())
                .andExpect(jsonPath("$.siteRead").value(true))
                .andExpect(jsonPath("$.suggestions", hasSize(2)))
                .andExpect(jsonPath("$.suggestions[0].name").value("Board Heroes"))
                .andExpect(jsonPath("$.suggestions[0].domain").value("board-heroes.ch"))
                .andExpect(jsonPath("$.suggestions[1].name").value("Alpin Schule"))
                .andExpect(jsonPath("$.suggestions[1].domain").doesNotExist());

        String instruction = REQUESTS.getLast().instruction();
        assertTrue(instruction.contains("- Skischule Nord\n") && instruction.contains("\"category\":\"Snowboardschule\""), instruction);
        assertTrue(instruction.contains("at most " + (plans.get("pro").competitorsPerDomain() - 1) + " competitors"), instruction);
        assertEquals(1, db.sql("SELECT count(*) FROM brand WHERE project_id = :p AND kind = 'competitor'")
                .param("p", project).query(Integer.class).single());
        assertEquals(1, db.sql("SELECT count(*) FROM onboarding_llm_call WHERE project_id = :p AND account_id = :a "
                        + "AND purpose = 'competitor_suggestions' AND outcome = 'ok' AND cost_chf > 0")
                .param("p", project).param("a", s.accountId()).query(Integer.class).single());
    }

    @Test
    void competitorsFitTheFreeSlotsAndAFullPlanCallsNoModel() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        int max = plans.get("free").competitorsPerDomain();
        for (int i = 1; i < max; i++) {
            addCompetitor(s, project, "Rival " + i).andExpect(status().isCreated());
        }
        competitors = "{\"competitors\":[{\"name\":\"One\",\"domain\":\"\"},{\"name\":\"Two\",\"domain\":\"\"}]}";
        suggestCompetitors(s, project).andExpect(status().isOk()).andExpect(jsonPath("$.suggestions", hasSize(1)));
        addCompetitor(s, project, "One").andExpect(status().isCreated());
        CALLS.set(0);
        suggestCompetitors(s, project).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.limit").value("competitorsPerDomain")).andExpect(jsonPath("$.allowed").value(max));
        assertEquals(0, CALLS.get());
    }

    @Test
    void competitorsMayBeEmptyFailOrBelongToAnotherAccount() throws Exception {
        Session s = signIn();
        UUID project = project(s, "free", "[\"de\"]");
        competitors = "{\"competitors\":[]}";
        suggestCompetitors(s, project).andExpect(status().isOk()).andExpect(jsonPath("$.suggestions", hasSize(0)));
        competitors = "{\"oops\":1}";
        suggestCompetitors(s, project).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reason").value("suggestions_unavailable"));
        assertEquals(1, db.sql("SELECT count(*) FROM onboarding_llm_call WHERE project_id = :p AND outcome = 'invalid' AND cost_chf > 0")
                .param("p", project).query(Integer.class).single());
        CALLS.set(0);
        suggestCompetitors(signIn(), project).andExpect(status().isNotFound());
        assertEquals(0, CALLS.get());
    }
}
