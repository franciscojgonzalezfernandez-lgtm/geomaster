package com.geomaster.core.freetool;

import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.extraction.Extractor;
import com.geomaster.core.extraction.ExtractorPrompt;
import com.geomaster.core.extraction.ExtractorProperties;
import com.geomaster.core.observability.ScanTelemetry;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.FakeAdapter;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.scan.LlmCallRepository;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/** One anonymous check end to end with fake providers over a real Postgres (free-tool REQ-5, REQ-8, REQ-12). */
class FreeCheckRunnerTest extends ApiTestSupport {

    private static final ProvidersProperties.Prices PRICES =
            new ProvidersProperties.Prices("test", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN);
    private static final String ANSWER = "Snowboard Heroes ist beliebt. Auch Ride Flumserberg hat gute Kurse.";
    private static final String BRANDS = """
            {"brands":[
              {"name":"Ride Flumserberg","domain":null,"sentiment":"positive","recommended":true,"evidence":"Ride Flumserberg hat gute Kurse"},
              {"name":"Snowboard Heroes","domain":null,"sentiment":"positive","recommended":true,"evidence":"Snowboard Heroes ist beliebt"},
              {"name":"Invented School","domain":null,"sentiment":"neutral","recommended":false,"evidence":"Invented School"}]}
            """;
    /** 1,000 tokens at 1 per million, at CHF 1 per dollar: the question and the extraction cost this each. */
    private static final String STRUCTURED_COST = "0.001";

    @Autowired
    FreeCheckRepository checks;
    @Autowired
    LlmCallRepository calls;
    @Autowired
    ProvidersProperties configured;

    private final String domain = "ride-" + UUID.randomUUID().toString().substring(0, 8) + ".ch";
    /** Unique per test, so that the shared answer cache never links two tests. */
    private final String question = "Wo lernt man snowboarden? " + UUID.randomUUID();

    private record Row(String status, String reason, String brand, String question, UUID call, String result, BigDecimal cost,
                       boolean finished) {}

    private static ProviderAdapter structured(Function<StructuredRequest, String> output) {
        return new ProviderAdapter() {
            @Override
            public Engine engine() {
                return Engine.CLAUDE;
            }

            @Override
            public ProviderAnswer answerWithSearch(AnswerRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public StructuredResult extractStructured(StructuredRequest r) {
                return new StructuredResult(output.apply(r), StructuredResult.END_TURN, r.model(), r.model(), 900, 100, Duration.ofMillis(1));
            }
        };
    }

    private static ProviderAnswer answer() {
        return new ProviderAnswer(ANSWER, List.of(new ProviderAnswer.Citation("https://example.com/a", "A")), List.of("q"), 1,
                new ProviderAnswer.Usage(800, 200), "fake", "fake-1", null, Duration.ofMillis(5));
    }

    private FreeCheckRunner runner(Function<AnswerRequest, ProviderAnswer> engine, String extraction, Duration timeout) {
        ProvidersProperties.EngineProperties p = configured.engine(Engine.OPENAI);
        ProvidersProperties providers = new ProvidersProperties(BigDecimal.ONE, Map.of("openai",
                new ProvidersProperties.EngineProperties(true, p.model(), null, p.maxSearches(), p.maxConcurrency(), p.timeout(), PRICES)));
        CostCalculator costs = new CostCalculator(providers);
        FreeQuestionWriter questions = new FreeQuestionWriter(structured(r ->
                "{\"brand\":\"Ride Flumserberg\",\"category\":\"Snowboardschule\",\"question\":\"" + question + "\"}"),
                new FreeQuestionProperties(true, null, "k", null, null, PRICES), costs);
        Extractor extractor = new Extractor(structured(r -> extraction), new ExtractorProperties(true, "ext-1", null, "k",
                "low", "disabled", 2000, Duration.ofSeconds(5), 1, PRICES), ExtractorPrompt.current(), costs);
        return new FreeCheckRunner(checks, d -> "home page of " + d, questions, List.of(new FakeAdapter(Engine.OPENAI, engine)),
                providers, costs, calls, extractor, new ScanTelemetry(OpenTelemetry.noop(), false), timeout, Clock.systemUTC());
    }

    private UUID run(FreeCheckRunner runner, Engine engine) throws Exception {
        FreeChecks.Request r = new FreeChecks.Request(domain, engine, "de", "CH", "client");
        UUID id = checks.insert(r, Instant.now());
        runner.submit(id, r).get(20, TimeUnit.SECONDS);
        return id;
    }

    private Row row(UUID id) {
        return db.sql("SELECT * FROM free_check WHERE id = :id").param("id", id)
                .query((rs, i) -> new Row(rs.getString("status"), rs.getString("fail_reason"), rs.getString("brand"),
                        rs.getString("question"), rs.getObject("llm_call_id", UUID.class), rs.getString("result"),
                        rs.getBigDecimal("cost_chf"), rs.getObject("finished_at") != null)).single();
    }

    @Test
    void aCheckStoresQuestionAnswerBrandsAndCost() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        FreeCheckRunner runner = runner(r -> {
            asked.incrementAndGet();
            assertThat(r.promptText()).isEqualTo(question);
            assertThat(r.country()).isEqualTo("CH");
            return answer();
        }, BRANDS, Duration.ofSeconds(15));

        Row row = row(run(runner, Engine.OPENAI));
        assertThat(row.status()).isEqualTo("done");
        assertThat(row.finished()).isTrue();
        assertThat(row.brand()).isEqualTo("Ride Flumserberg");
        assertThat(row.question()).isEqualTo(question);
        // Order of the answer, not of the model; the brand the answer does not contain is dropped.
        assertThat(row.result().replace(" ", "")).contains("SnowboardHeroes").doesNotContain("Invented");
        assertThat(json(row, "brands,0,name")).isEqualTo("Snowboard Heroes");
        assertThat(json(row, "brands,0,own")).isEqualTo("false");
        assertThat(json(row, "brands,1,position")).isEqualTo("2");
        assertThat(json(row, "brands,1,own")).isEqualTo("true");
        assertThat(row.cost()).isEqualByComparingTo("0.002"); // question + extraction
        assertThat(callCost(row)).isEqualByComparingTo("0.011"); // tokens 0.001 + one search 0.01, in llm_call only

        // The same question again today is not paid twice.
        Row second = row(run(runner, Engine.OPENAI));
        assertThat(second.call()).isEqualTo(row.call());
        assertThat(second.status()).isEqualTo("done");
        assertThat(asked).hasValue(1);
    }

    @Test
    void aFailingStepEndsTheCheckWithItsReasonAndKeepsTheCost() throws Exception {
        Row engine = row(run(runner(r -> {
            throw new ProviderException("overloaded", true, null);
        }, BRANDS, Duration.ofSeconds(15)), Engine.OPENAI));
        assertThat(engine.status()).isEqualTo("failed");
        assertThat(engine.reason()).isEqualTo("engine_failed");
        assertThat(engine.finished()).isTrue();
        assertThat(engine.cost()).isEqualByComparingTo(STRUCTURED_COST);

        Row extraction = row(run(runner(r -> answer(), "not json", Duration.ofSeconds(15)), Engine.OPENAI));
        assertThat(extraction.reason()).isEqualTo("extraction_failed");
        assertThat(extraction.cost()).isEqualByComparingTo("0.002");

        Row disabled = row(run(runner(r -> answer(), BRANDS, Duration.ofSeconds(15)), Engine.CLAUDE));
        assertThat(disabled.status()).isEqualTo("failed");
    }

    @Test
    void aLateAnswerDoesNotReopenATimedOutCheckButItsCostIsRecorded() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger asked = new AtomicInteger();
        FreeCheckRunner runner = runner(r -> {
            asked.incrementAndGet();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException("a call already sent must not be interrupted", e);
            }
            return answer();
        }, BRANDS, Duration.ofSeconds(1));

        UUID id = run(runner, Engine.OPENAI);
        assertThat(row(id).status()).isEqualTo("failed");
        assertThat(row(id).reason()).isEqualTo("timeout");
        assertThat(asked).hasValue(1);

        release.countDown();
        Instant limit = Instant.now().plusSeconds(10);
        while (storedCalls() == 0 && Instant.now().isBefore(limit)) {
            Thread.sleep(20);
        }
        assertThat(storedCalls()).isEqualTo(1); // billed, so recorded
        Thread.sleep(200);
        assertThat(row(id).status()).isEqualTo("failed");
        assertThat(row(id).cost()).isEqualByComparingTo(STRUCTURED_COST); // no extraction was paid for nobody
    }

    private int storedCalls() {
        return db.sql("SELECT count(*) FROM llm_call WHERE prompt_sha256 = encode(sha256(convert_to(:q, 'UTF8')), 'hex')")
                .param("q", question).query(Integer.class).single();
    }

    private BigDecimal callCost(Row row) {
        return db.sql("SELECT cost_chf FROM llm_call WHERE id = :id").param("id", row.call()).query(BigDecimal.class).single();
    }

    private String json(Row row, String path) {
        return db.sql("SELECT CAST(:j AS jsonb) #>> CAST(:p AS text[])").param("j", row.result()).param("p", "{" + path + "}")
                .query(String.class).single();
    }
}
