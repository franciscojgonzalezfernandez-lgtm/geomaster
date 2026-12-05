package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Output validation and the verbatim quote check (recommendations REQ-7, REQ-8). */
class RecommendationWriterTest {

    static final UUID UNIT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final String EXCERPT = "Zum Snowboarden lernen empfehle ich Snowboard Heroes in Flumserberg.";

    static RecommendationWriter.Item item(String id) {
        return new RecommendationWriter.Item(id, "create_faq", Map.of("topic", "how_to"), "de", 20, 0, 2.0, 6.5,
                List.of(new RecommendationWriter.AffectedPrompt("Wie lerne ich snowboarden?", "openai", "Snowboard Heroes")),
                List.of(new RecommendationWriter.Excerpt(UNIT, EXCERPT)));
    }

    static String json(String id, String title, String quote, String unit) {
        return """
                {"recommendations": [{"id": "%s", "title": "%s", "whyItMatters": "Antworten nennen nur Heroes.",
                  "startHere": "Schreibe eine FAQ-Seite.", "assumptions": ["Seite wird indexiert", ""],
                  "evidence": {"unitId": "%s", "quote": "%s"}}]}""".formatted(id, title, unit, quote);
    }

    @Test
    void keepsAVerbatimQuote() {
        Map<String, RecommendationWriter.Written> w = RecommendationWriter.parse(
                json("c1", "FAQ zum Snowboarden lernen", "empfehle ich Snowboard Heroes", UNIT.toString()), List.of(item("c1")));
        RecommendationWriter.Written c1 = w.get("c1");
        assertEquals("FAQ zum Snowboarden lernen", c1.title());
        assertEquals(UNIT, c1.quoteUnit());
        assertEquals("empfehle ich Snowboard Heroes", c1.quote());
        assertEquals(List.of("Seite wird indexiert"), c1.assumptions());
    }

    @Test
    void dropsAQuoteThatIsNotVerbatimOrFromAnotherUnit() {
        RecommendationWriter.Written paraphrased = RecommendationWriter.parse(
                json("c1", "FAQ", "empfiehlt Snowboard Heroes sehr", UNIT.toString()), List.of(item("c1"))).get("c1");
        assertNull(paraphrased.quote());
        assertNull(paraphrased.quoteUnit());
        RecommendationWriter.Written wrongUnit = RecommendationWriter.parse(
                json("c1", "FAQ", "empfehle ich Snowboard Heroes", UUID.randomUUID().toString()), List.of(item("c1"))).get("c1");
        assertNull(wrongUnit.quote());
    }

    @Test
    void dropsItemsWithUnknownIdsOrOverlongFields() {
        assertEquals(Map.of(), RecommendationWriter.parse(json("c9", "FAQ", "", ""), List.of(item("c1"))));
        assertEquals(Map.of(), RecommendationWriter.parse(json("c1", "x".repeat(121), "", ""), List.of(item("c1"))));
        assertEquals(Map.of(), RecommendationWriter.parse(json("c1", " ", "", ""), List.of(item("c1"))));
    }

    @Test
    void anUnexpectedRootIsInvalid() {
        assertNull(RecommendationWriter.parse("not json", List.of(item("c1"))));
        assertNull(RecommendationWriter.parse("{\"items\": []}", List.of(item("c1"))));
    }

    @Test
    void theDocumentCarriesCandidatesAndTheInstructionTheLanguage() {
        RecommendationWriter.Request r = new RecommendationWriter.Request("Ride Flumserberg", "rideflumserberg.ch", "es",
                List.of(item("c1")));
        String doc = RecommendationWriter.document(r);
        assertTrue(doc.contains("\"id\":\"c1\"") && doc.contains(EXCERPT) && doc.contains("Snowboard Heroes"), doc);
        assertTrue(RecommendationWriter.instruction(r).contains("Spanish (es)"));
    }
}
