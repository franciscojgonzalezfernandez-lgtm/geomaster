package com.geomaster.core.artifacts;

import com.geomaster.core.artifacts.ArtifactGenerator.Request;
import com.geomaster.core.artifacts.ArtifactGenerator.Result;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.rag.HybridRetriever.RetrievedChunk;
import com.geomaster.core.recommendations.RecommendationType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The generation call with a scripted adapter: input, strict parsing, grounding and retry feedback (artifacts T6; REQ-9..REQ-13). */
class ArtifactGeneratorTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final ArtifactProperties PROPS = new ArtifactProperties(true, null, null, null, null, null, null,
            new ProvidersProperties.Prices("anthropic-test", new BigDecimal("2.00"), new BigDecimal("10.00"), BigDecimal.ZERO));
    static final CostCalculator COSTS = new CostCalculator(new ProvidersProperties(new BigDecimal("0.80"), Map.of()));
    static final List<RetrievedChunk> CHUNKS = List.of(
            chunk("https://rideflumserberg.ch/de/kurse", "own", "Privatkurse", "Ride Flumserberg ist eine Snowboardschule "
                    + "am Tannenboden. Ein Privatkurs kostet CHF 89 pro Stunde. Anfänger lernen die ersten Kurven an einem Vormittag."),
            chunk("https://guide.example/flumserberg", "cited", null, "Der Flumserberg hat fünfzehn Lifte und einen Snowpark."));

    static RetrievedChunk chunk(String url, String kind, String heading, String text) {
        return new RetrievedChunk(UUID.randomUUID(), UUID.randomUUID(), url, kind, "de", heading, text, 0.03);
    }

    static Request request(ArtifactType type, RecommendationType recommendation) {
        return new Request(type, recommendation, "de", "Ride Flumserberg", "rideflumserberg.ch",
                "Beantworte die Preisfragen auf der Kursseite", "Die Antworten nennen keine Preise.", "FAQ ergänzen.",
                List.of("Was kostet ein Snowboardkurs am Flumserberg?"), List.of("Preise nennt die Schule nicht."), CHUNKS, false);
    }

    static ArtifactGenerator generator(Function<StructuredRequest, StructuredResult> behaviour, List<StructuredRequest> seen) {
        return new ArtifactGenerator(new ProviderAdapter() {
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
                seen.add(request);
                return behaviour.apply(request);
            }
        }, PROPS, COSTS);
    }

    static StructuredResult answer(String json, String stop) {
        return new StructuredResult(json, stop, PROPS.model(), PROPS.model(), 7_000, 1_000, Duration.ofMillis(3));
    }

    static String faq(int items, String source) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < items; i++) {
            list.add(Map.of("question", "Frage " + i + "?", "answer", "Ein Privatkurs kostet CHF 89 pro Stunde.",
                    "sources", List.of(source)));
        }
        return JSON.writeValueAsString(Map.of("items", list));
    }

    @Test
    void sendsOnlyTheBoundedInputWithIdsAndReturnsContentSourcesAndCost() {
        List<StructuredRequest> seen = new ArrayList<>();
        Result r = generator(q -> answer(faq(5, "c1"), StructuredResult.END_TURN), seen)
                .generate(request(ArtifactType.FAQ, RecommendationType.CREATE_FAQ), List.of());

        assertTrue(r.ok(), r.violations().toString());
        assertEquals(5, JSON.readTree(r.content()).get("items").size());
        assertEquals(1, r.sources().size()); // only the source the artifact names
        assertEquals("c1", r.sources().getFirst().id());
        assertEquals("own", r.sources().getFirst().kind());
        assertEquals("https://rideflumserberg.ch/de/kurse", r.sources().getFirst().url());
        assertEquals(new BigDecimal("0.019200"), r.cost().chf()); // (7k × 2 + 1k × 10) / 1M USD × 0.80
        assertEquals("anthropic-test", r.cost().priceVersion());

        StructuredRequest sent = seen.getFirst();
        assertEquals(1, seen.size());
        assertEquals("claude-sonnet-5-5", sent.model());
        assertEquals(ArtifactTypes.schema(ArtifactType.FAQ), sent.schema());
        assertTrue(sent.system().contains("FAQ block"));
        var doc = JSON.readTree(sent.document());
        assertEquals("c2", doc.get("chunks").get(1).get("id").asString());
        assertEquals("cited", doc.get("chunks").get(1).get("kind").asString());
        assertTrue(doc.get("chunks").get(0).get("text").asString().startsWith("Privatkurse\n"));
        assertEquals("e1", doc.get("evidence").get(0).get("id").asString());
        assertEquals("create_faq", doc.get("recommendation").get("type").asString());
        assertTrue(sent.instruction().contains("Ride Flumserberg (rideflumserberg.ch)"));
        assertTrue(sent.instruction().contains("German (de)"));
        assertFalse(sent.instruction().contains("previous attempt"));
    }

    @Test
    void outputThatMissesTheTypeShapeIsInvalidAndStillCosts() {
        Result few = generator(q -> answer(faq(4, "c1"), StructuredResult.END_TURN), new ArrayList<>())
                .generate(request(ArtifactType.FAQ, RecommendationType.CREATE_FAQ), List.of());
        assertEquals(ArtifactGenerator.INVALID_OUTPUT, few.outcome());
        assertEquals(List.of("invalid_output:items needs at least 5 items"), few.violations());
        assertNull(few.content());
        assertEquals(new BigDecimal("0.019200"), few.cost().chf());

        for (String bad : List.of("not json", "[]", faq(11, "c1"), "{\"items\":[{\"question\":\"?\"}]}")) {
            assertEquals(ArtifactGenerator.INVALID_OUTPUT, generator(q -> answer(bad, StructuredResult.END_TURN), new ArrayList<>())
                    .generate(request(ArtifactType.FAQ, RecommendationType.CREATE_FAQ), List.of()).outcome(), bad);
        }
        String brief = "{\"title\":\"t\",\"audience\":\"a\",\"searchIntent\":\"s\",\"keyMessages\":[{\"text\":\"m\",\"sources\":[\"c1\"]}],"
                + "\"outline\":[{\"heading\":\"h\",\"points\":[]}],\"facts\":[],\"sourcesToEarn\":[]}";
        assertEquals(List.of("invalid_output:points needs at least 1 items"),
                generator(q -> answer(brief, StructuredResult.END_TURN), new ArrayList<>())
                        .generate(request(ArtifactType.BRIEF, RecommendationType.QUOTE_BLOCK), List.of()).violations());
    }

    @Test
    void anUngroundedAttemptReportsViolationsThatTheRetryListsToTheModel() {
        List<StructuredRequest> seen = new ArrayList<>();
        ArtifactGenerator generator = generator(q -> answer(faq(5, seen.size() == 1 ? "c7" : "c1"), StructuredResult.END_TURN), seen);
        Request request = request(ArtifactType.FAQ, RecommendationType.CREATE_FAQ);

        Result first = generator.generate(request, List.of());
        assertEquals(ArtifactGenerator.GROUNDING_FAILED, first.outcome());
        assertEquals(List.of("unknown_source:c7"), first.violations());
        assertNull(first.content());

        Result second = generator.generate(request, first.violations());
        assertTrue(second.ok());
        assertTrue(seen.get(1).instruction().contains("previous attempt was rejected"));
        assertTrue(seen.get(1).instruction().contains("- unknown_source:c7"));
    }

    @Test
    void schemaArtifactIsCheckedAgainstOwnChunksAndToldItsTypes() {
        List<StructuredRequest> seen = new ArrayList<>();
        Function<String, String> schema = price -> JSON.writeValueAsString(Map.of("sources", List.of("c1"), "jsonld",
                JSON.writeValueAsString(Map.of("@context", "https://schema.org", "@type", "LocalBusiness", "name", "Ride Flumserberg",
                        "makesOffer", Map.of("@type", "Offer", "price", price)))));
        Request request = request(ArtifactType.SCHEMA, RecommendationType.TECHNICAL);

        assertTrue(generator(q -> answer(schema.apply("89"), StructuredResult.END_TURN), seen).generate(request, List.of()).ok());
        assertTrue(seen.getFirst().instruction().contains("Allowed @type values: FAQPage, Organization, LocalBusiness"));
        assertTrue(seen.getFirst().instruction().contains("Expected top-level @type: Organization or LocalBusiness"));
        assertEquals(List.of("ungrounded_fact:price=60"), generator(q -> answer(schema.apply("60"), StructuredResult.END_TURN), seen)
                .generate(request, List.of()).violations());
    }

    @Test
    void providerFailuresAndStopsAreOutcomesNotExceptions() {
        Request request = request(ArtifactType.FAQ, RecommendationType.CREATE_FAQ);
        Result down = generator(q -> {
            throw new ProviderException("timeout", true, null);
        }, new ArrayList<>()).generate(request, List.of());
        assertEquals("error", down.outcome());
        assertNull(down.call());
        assertNull(down.cost());

        Result refused = generator(q -> answer("", StructuredResult.REFUSAL), new ArrayList<>()).generate(request, List.of());
        assertEquals("refusal", refused.outcome());
        assertEquals(new BigDecimal("0.019200"), refused.cost().chf());
        assertEquals("max_tokens", generator(q -> answer("{\"items\":[", StructuredResult.MAX_TOKENS), new ArrayList<>())
                .generate(request, List.of()).outcome());
    }

    @Test
    void aTypeTheRecommendationDoesNotOfferIsRefusedBeforeAnyCall() {
        List<StructuredRequest> seen = new ArrayList<>();
        ArtifactGenerator generator = generator(q -> answer(faq(5, "c1"), StructuredResult.END_TURN), seen);
        assertThrows(IllegalArgumentException.class,
                () -> generator.generate(request(ArtifactType.FAQ, RecommendationType.TECHNICAL), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> generator.generate(request(ArtifactType.BRIEF, RecommendationType.TRACK_EMERGING_COMPETITOR), List.of()));
        assertTrue(seen.isEmpty());
    }
}
