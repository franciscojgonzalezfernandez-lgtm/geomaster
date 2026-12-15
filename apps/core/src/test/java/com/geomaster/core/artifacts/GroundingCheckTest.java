package com.geomaster.core.artifacts;

import com.geomaster.core.artifacts.GroundingCheck.Given;
import com.geomaster.core.recommendations.RecommendationType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Source ids, JSON-LD facts and third-party copying (artifacts T6; REQ-10..REQ-13), and the type mapping (REQ-9). */
class GroundingCheckTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final String CITED_TEXT = "The resort above the Walensee has fifteen lifts and a snow park that local "
            + "riders rate as the best place to learn freestyle in eastern Switzerland.";
    static final List<Given> GIVEN = List.of(
            new Given("c1", "own", "https://rideflumserberg.ch/en/lessons", "Private lessons\nRide Flumserberg is a "
                    + "snowboard school at Tannenboden, Flumserberg. A private lesson costs CHF 89.– per hour. "
                    + "Tannenbodenstrasse 12, 8898 Flumserberg. Beginners learn their first turns in one morning."),
            new Given("c2", "cited", "https://guide.example/flumserberg", CITED_TEXT),
            new Given("e1", "answer", null, "For snowboard lessons in Flumserberg, most guides name the ski school."));
    static final List<String> TYPES = new ArtifactProperties(null, null, null, null, null, null, null, null).schemaTypes();

    static List<String> check(ArtifactType type, Object content, boolean crossLanguage) {
        return GroundingCheck.check(type, JSON.valueToTree(content), GIVEN, "Ride Flumserberg", "rideflumserberg.ch",
                TYPES, crossLanguage);
    }

    static Map<String, Object> faq(String answer, List<String> sources) {
        return Map.of("items", List.of(Map.of("question", "How much is a lesson?", "answer", answer, "sources", sources)));
    }

    static List<String> schema(Map<String, Object> jsonLd, boolean crossLanguage) {
        return check(ArtifactType.SCHEMA, Map.of("jsonld", JSON.writeValueAsString(jsonLd), "sources", List.of("c1")), crossLanguage);
    }

    @Test
    void knownSourcesPassAndUnknownOrMissingOnesAreNamed() {
        assertEquals(List.of(), check(ArtifactType.FAQ, faq("A private lesson costs CHF 89 per hour.", List.of("c1", "e1")), false));
        assertEquals(List.of("unknown_source:c9"), check(ArtifactType.FAQ, faq("It costs CHF 89.", List.of("c1", "c9")), false));
        assertEquals(List.of("missing_sources:items[0]"), check(ArtifactType.FAQ, faq("It costs CHF 89.", List.of()), false));
    }

    @Test
    void briefMayOnlySendTheWriterToCitedPagesItWasGiven() {
        Map<String, Object> claim = Map.of("text", "Lessons start at Tannenboden.", "sources", List.of("c1"));
        Map<String, Object> brief = Map.of("title", "t", "audience", "a", "searchIntent", "s", "keyMessages", List.of(claim),
                "outline", List.of(Map.of("heading", "h", "points", List.of(claim))), "facts", List.of(claim),
                "sourcesToEarn", List.of(Map.of("url", "https://guide.example/flumserberg", "why", "cited"),
                        Map.of("url", "https://invented.example/top-10", "why", "made up")));
        assertEquals(List.of("unknown_url:https://invented.example/top-10"), check(ArtifactType.BRIEF, brief, false));
    }

    @Test
    void twelveConsecutiveWordsFromACitedChunkAreCopyingElevenAreNot() {
        List<String> words = GroundingCheck.words(CITED_TEXT);
        String twelve = String.join(" ", words.subList(2, 14));
        String eleven = String.join(" ", words.subList(2, 13));
        assertEquals(List.of("copied_text:c2"), check(ArtifactType.FAQ, faq("Guides say: " + twelve + ".", List.of("c2")), false));
        assertEquals(List.of(), check(ArtifactType.FAQ, faq("Guides say: " + eleven + ".", List.of("c2")), false));
        // the client's own text may be reused
        assertEquals(List.of(), check(ArtifactType.FAQ, faq(GIVEN.getFirst().text(), List.of("c1")), false));
    }

    @Test
    void jsonLdMustParseAndUseAllowedTypes() {
        assertEquals(List.of("jsonld_not_an_object"),
                check(ArtifactType.SCHEMA, Map.of("jsonld", "{not json", "sources", List.of("c1")), false));
        assertEquals(List.of("jsonld_without_type"), schema(Map.of("@context", "https://schema.org"), false));
        assertEquals(List.of("type_not_allowed:AggregateRating"), schema(Map.of("@type", "LocalBusiness",
                "name", "Ride Flumserberg", "aggregateRating", Map.of("@type", "AggregateRating", "ratingValue", 4.9)), false));
    }

    @Test
    void jsonLdFactsMustBeInOwnChunks() {
        Map<String, Object> address = Map.of("@type", "PostalAddress", "streetAddress", "Tannenbodenstrasse 12",
                "postalCode", "8898", "addressLocality", "Flumserberg", "addressCountry", "CH");
        assertEquals(List.of(), schema(Map.of("@context", "https://schema.org", "@type", "LocalBusiness",
                "name", "Ride Flumserberg", "url", "https://www.rideflumserberg.ch/", "address", address,
                "makesOffer", Map.of("@type", "Offer", "name", "Private lessons", "price", 89.00, "priceCurrency", "CHF")), false));

        List<String> violations = schema(Map.of("@type", "LocalBusiness", "name", "Flumserberg Snow Academy",
                "url", "https://other.example/", "address", Map.of("@type", "PostalAddress", "postalCode", "8000"),
                "makesOffer", Map.of("@type", "Offer", "price", "75")), false);
        assertTrue(violations.containsAll(List.of("ungrounded_fact:name=Flumserberg Snow Academy",
                "ungrounded_fact:url=https://other.example/", "ungrounded_fact:postalCode=8000",
                "ungrounded_fact:price=75")), violations.toString());
    }

    @Test
    void faqPageAnswersMustRestOnOwnChunks() {
        assertEquals(List.of(), schema(faqPage("A private lesson costs CHF 89 per hour at Ride Flumserberg."), false));
        assertEquals(1, schema(faqPage("A private lesson costs CHF 120 per hour."), false).size()); // number not on the site
        assertEquals(1, schema(faqPage("We rent helmets, goggles and avalanche equipment daily."), false).size());
        // own chunks in another language: only the numbers are held against them
        assertEquals(List.of(), schema(faqPage("Eine Privatstunde kostet CHF 89 pro Stunde."), true));
        assertEquals(1, schema(faqPage("Eine Privatstunde kostet CHF 120 pro Stunde."), true).size());
    }

    static Map<String, Object> faqPage(String answer) {
        return Map.of("@context", "https://schema.org", "@type", "FAQPage", "mainEntity", List.of(Map.of(
                "@type", "Question", "name", "How much is a private lesson?",
                "acceptedAnswer", Map.of("@type", "Answer", "text", answer))));
    }

    @Test
    void recommendationTypesMapToTheDesignTable() {
        assertEquals(List.of(ArtifactType.FAQ, ArtifactType.SCHEMA), ArtifactTypes.allowed(RecommendationType.CREATE_FAQ));
        assertEquals(List.of(ArtifactType.BRIEF, ArtifactType.FAQ), ArtifactTypes.allowed(RecommendationType.QUOTE_BLOCK));
        assertEquals(List.of(ArtifactType.BRIEF, ArtifactType.FAQ), ArtifactTypes.allowed(RecommendationType.AMPLIFY_POSITIVE));
        assertEquals(List.of(ArtifactType.SCHEMA), ArtifactTypes.allowed(RecommendationType.TECHNICAL));
        assertEquals(List.of(), ArtifactTypes.allowed(RecommendationType.TRACK_EMERGING_COMPETITOR));
        for (RecommendationType t : List.of(RecommendationType.COMPARISON_CONTENT, RecommendationType.CLOSE_COMPETITOR_GAP,
                RecommendationType.ENTER_CITED_SOURCES, RecommendationType.INCREASE_VISIBILITY, RecommendationType.INCREASE_PROMINENCE)) {
            assertEquals(List.of(ArtifactType.BRIEF), ArtifactTypes.allowed(t), t.id());
        }
        assertEquals(List.of("FAQPage"), ArtifactTypes.suggestedSchemaTypes(RecommendationType.CREATE_FAQ));
        for (ArtifactType t : ArtifactType.values()) {
            assertEquals(Boolean.FALSE, ArtifactTypes.schema(t).get("additionalProperties"), t.id());
            assertEquals(t, ArtifactType.of(t.id()).orElseThrow());
        }
    }
}
