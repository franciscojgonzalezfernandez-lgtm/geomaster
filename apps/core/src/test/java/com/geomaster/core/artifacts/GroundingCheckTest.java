package com.geomaster.core.artifacts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shape, source ids, JSON-LD facts and the copy check (artifacts REQ-10..REQ-13). */
class GroundingCheckTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final GroundingCheck CHECK = new GroundingCheck(ArtifactProperties.DEFAULT_SCHEMA_TYPES);
    static final String OWN = "Ride Flumserberg, Tannenboden 12, 8898 Flumserberg. Telefon 081 720 12 34. "
            + "Snowboardkurs für Kinder ab 6 Jahren: 3 Tage CHF 290.-";
    static final String CITED = "The best snowboard schools in Flumserberg offer private lessons for beginners "
            + "and advanced riders every day of the winter season from December to April";
    static final Map<String, GroundingCheck.Source> SOURCES = Map.of(
            "e1", new GroundingCheck.Source("e1", "answer", null, "Snowboard Heroes is popular."),
            "c1", new GroundingCheck.Source("c1", "own", "https://rideflumserberg.ch/kurse", OWN),
            "c2", new GroundingCheck.Source("c2", "cited", "https://example.com/schools", CITED));

    static List<GroundingCheck.Violation> check(ArtifactType t, String json) {
        return CHECK.check(t, JSON.readTree(json), SOURCES, "Ride Flumserberg", "rideflumserberg.ch");
    }

    static Set<String> kinds(List<GroundingCheck.Violation> v) {
        return Set.copyOf(v.stream().map(GroundingCheck.Violation::kind).toList());
    }

    static String faq(int n, String answer, String sources) {
        StringBuilder s = new StringBuilder("{\"items\":[");
        for (int i = 0; i < n; i++) {
            s.append(i == 0 ? "" : ",").append("{\"question\":\"Q").append(i).append("?\",\"answer\":\"")
                    .append(answer).append("\",\"sources\":").append(sources).append('}');
        }
        return s.append("]}").toString();
    }

    @Test
    void aGroundedFaqPasses() {
        assertEquals(List.of(), check(ArtifactType.FAQ, faq(5, "Ab 6 Jahren, 3 Tage für CHF 290.", "[\"c1\",\"e1\"]")));
    }

    @Test
    void faqShapeAndSourceProblemsAreReported() {
        assertEquals(Set.of("invalid"), kinds(check(ArtifactType.FAQ, faq(4, "Ja.", "[\"c1\"]"))));
        assertEquals(Set.of("invalid"), kinds(check(ArtifactType.FAQ, faq(5, "wort ".repeat(81), "[\"c1\"]"))));
        List<GroundingCheck.Violation> unknown = check(ArtifactType.FAQ, faq(5, "Ja.", "[\"c9\"]"));
        assertEquals(Set.of("ungrounded"), kinds(unknown));
        assertTrue(unknown.getFirst().message().contains("unknown source c9"), unknown.toString());
        assertEquals(Set.of("ungrounded"), kinds(check(ArtifactType.FAQ, faq(5, "Ja.", "[]"))));
    }

    @Test
    void twelveWordsCopiedFromACitedPageFailButElevenPass() {
        String twelve = "offer private lessons for beginners and advanced riders every day of the";
        String eleven = "offer private lessons for beginners and advanced riders every day of";
        List<GroundingCheck.Violation> v = check(ArtifactType.FAQ, faq(5, "We " + twelve, "[\"c2\"]"));
        assertTrue(v.getFirst().message().contains("from c2"), v.toString());
        assertEquals(List.of(), check(ArtifactType.FAQ, faq(5, "We " + eleven, "[\"c2\"]")));
        assertEquals(List.of(), check(ArtifactType.FAQ, faq(5, OWN.substring(0, 70), "[\"c1\"]")), "own text may be reused");
    }

    @Test
    void briefNeedsSourcedClaimsAndCitedPagesToEarn() {
        String ok = """
                {"title":"Snowboardkurse für Kinder","audience":"Eltern","searchIntent":"Wo lernt mein Kind snowboarden?",
                 "keyMessages":[{"text":"Kurse ab 6 Jahren","sources":["c1"]}],
                 "outline":[{"heading":"Kurse","points":[{"text":"3 Tage","sources":["c1"]}]}],
                 "facts":[], "sourcesToEarn":[{"url":"%s","why":"Wird zitiert"}]}""";
        assertEquals(List.of(), check(ArtifactType.BRIEF, ok.formatted("https://example.com/schools")));
        assertEquals(Set.of("ungrounded"), kinds(check(ArtifactType.BRIEF, ok.formatted("https://invented.ch/"))));
        assertEquals(Set.of("invalid"), kinds(check(ArtifactType.BRIEF, ok.formatted("https://example.com/schools")
                .replace("\"outline\":[{\"heading\":\"Kurse\",\"points\":[{\"text\":\"3 Tage\",\"sources\":[\"c1\"]}]}]",
                        "\"outline\":[]"))));
    }

    static String schema(String jsonld) {
        return JSON.writeValueAsString(Map.of("jsonld", jsonld, "sources", List.of("c1")));
    }

    @Test
    void schemaWithFactsFromOwnPagesPasses() {
        String ld = """
                {"@context":"https://schema.org","@type":"LocalBusiness","name":"Ride Flumserberg",
                 "url":"https://www.rideflumserberg.ch/","telephone":"+41 81 720 12 34",
                 "address":{"@type":"PostalAddress","streetAddress":"Tannenboden 12","postalCode":"8898","addressLocality":"Flumserberg"},
                 "makesOffer":{"@type":"Offer","price":"290","priceCurrency":"CHF"}}""";
        assertEquals(List.of(), check(ArtifactType.SCHEMA, schema(ld)));
    }

    @Test
    void schemaRejectsInventedFactsTypesAndBadJson() {
        assertEquals(Set.of("invalid"), kinds(check(ArtifactType.SCHEMA, schema("{not json"))));
        List<GroundingCheck.Violation> v = check(ArtifactType.SCHEMA, schema("""
                {"@context":"https://schema.org","@type":"Event","telephone":"+41 44 000 00 00",
                 "address":{"@type":"PostalAddress","streetAddress":"Bahnhofstrasse 1"},
                 "makesOffer":{"@type":"Offer","price":"350"},"url":"https://other.ch/"}"""));
        String all = v.toString();
        assertEquals(5, v.size(), all);
        assertTrue(all.contains("Event") && all.contains("telephone") && all.contains("Bahnhofstrasse")
                && all.contains("350") && all.contains("other.ch"), all);
    }

    @Test
    void faqPageAnswersMayParaphraseButNotInventNumbers() {
        String ld = """
                {"@context":"https://schema.org","@type":"FAQPage","mainEntity":[{"@type":"Question",
                 "name":"Ab welchem Alter?","acceptedAnswer":{"@type":"Answer","text":"Kinder ab %s Jahren sind willkommen."}}]}""";
        assertEquals(List.of(), check(ArtifactType.SCHEMA, schema(ld.formatted("6"))));
        assertEquals(Set.of("ungrounded"), kinds(check(ArtifactType.SCHEMA, schema(ld.formatted("4")))));
    }

    @Test
    void schemaWithoutOwnPagesFails() {
        JsonNode out = JSON.readTree(JSON.writeValueAsString(Map.of("jsonld", "{\"@type\":\"Organization\"}",
                "sources", List.of("c2"))));
        List<GroundingCheck.Violation> v = CHECK.check(ArtifactType.SCHEMA, out,
                Map.of("c2", SOURCES.get("c2")), "Ride Flumserberg", "rideflumserberg.ch");
        assertTrue(v.toString().contains("none were given"), v.toString());
    }

    @Test
    void recommendationTypesOfferTheDesignTable() {
        assertEquals(Set.of(ArtifactType.FAQ, ArtifactType.SCHEMA), ArtifactType.allowedFor("create_faq"));
        assertEquals(Set.of(ArtifactType.BRIEF), ArtifactType.allowedFor("close_competitor_gap"));
        assertEquals(Set.of(), ArtifactType.allowedFor("track_emerging_competitor"));
        assertEquals(List.of("FAQPage"), ArtifactType.schemaHint("create_faq"));
        assertEquals(ArtifactType.SCHEMA, ArtifactType.of("schema").orElseThrow());
    }
}
