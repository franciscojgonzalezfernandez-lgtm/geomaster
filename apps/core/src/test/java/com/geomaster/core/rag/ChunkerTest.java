package com.geomaster.core.rag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sections, sizes, boilerplate removal and language detection (artifacts REQ-4, REQ-5). */
class ChunkerTest {

    private static String words(String word, int n) {
        return (word + " ").repeat(n).strip();
    }

    @Test
    void splitsOnHeadingsAndDropsBoilerplate() {
        String html = """
                <html lang="de-CH"><head><title>Ride Flumserberg</title><script>x()</script></head>
                <body><nav>Home Kurse Kontakt</nav><header>Logo</header>
                <h1>Snowboardkurse</h1><p>%s</p>
                <h2>Preise</h2><p>%s</p><ul><li>Halbtag</li><li>Ganztag</li></ul>
                <footer>Impressum</footer><!-- hidden --></body></html>
                """.formatted(words("Kurse", 80), words("Preis", 80));
        Chunker.ChunkedPage page = new Chunker(50, 200).chunk(html);

        assertEquals("de", page.locale());
        assertEquals("Ride Flumserberg", page.title());
        assertEquals(2, page.chunks().size());
        assertEquals("Snowboardkurse", page.chunks().get(0).heading());
        assertEquals("Preise", page.chunks().get(1).heading());
        assertTrue(page.chunks().get(1).text().endsWith("Halbtag\nGanztag"));
        String all = page.chunks().toString();
        assertFalse(all.contains("Impressum") || all.contains("Logo") || all.contains("Kontakt") || all.contains("x()"));
        assertEquals(0, page.chunks().get(0).ord());
        assertEquals(1, page.chunks().get(1).ord());
    }

    @Test
    void mergesShortSectionsAndSplitsLongOnes() {
        String shortSections = "<h2>A</h2><p>%s</p><h2>B</h2><p>%s</p>".formatted(words("eins", 10), words("zwei", 10));
        var merged = new Chunker(50, 200).chunk("<html lang=de><body>" + shortSections + "</body></html>").chunks();
        assertEquals(1, merged.size());
        assertEquals("A", merged.get(0).heading());

        String paragraphs = ("<p>" + words("lang", 100) + "</p>").repeat(6); // ~3000 chars, ~750 tokens
        var split = new Chunker(50, 200).chunk("<html lang=de><body><h2>Lang</h2>" + paragraphs + "</body></html>").chunks();
        assertTrue(split.size() >= 4);
        split.forEach(c -> assertTrue(c.tokens() <= 200, "chunk of " + c.tokens() + " tokens"));
        split.forEach(c -> assertEquals("Lang", c.heading()));
    }

    @Test
    void oneHugeSentenceIsCutHard() {
        var chunks = new Chunker(50, 100).chunk("<html lang=en><body><p>" + "a".repeat(2000) + "</p></body></html>").chunks();
        assertTrue(chunks.size() >= 5);
        chunks.forEach(c -> assertTrue(c.tokens() <= 100));
    }

    @Test
    void detectsLanguageFromStopWordsWhenLangIsMissingOrOther() {
        String fr = "<html><body><p>Nous proposons des cours pour les enfants et les adultes avec une école dans la station.</p></body></html>";
        assertEquals("fr", new Chunker(50, 200).chunk(fr).locale());
        String es = "<html lang=\"it\"><body><p>Ofrecemos clases para los niños y las familias con una escuela en el valle y por la tarde.</p></body></html>";
        assertEquals("es", new Chunker(50, 200).chunk(es).locale());
        assertNull(new Chunker(50, 200).chunk("<html><body><p>Lorem ipsum dolor sit amet.</p></body></html>").locale());
    }

    @Test
    void hashFollowsTheTextNotTheMarkup() {
        Chunker c = new Chunker(50, 200);
        String a = c.chunk("<html lang=en><body><p>Same text here</p><script>v1()</script></body></html>").contentHash();
        String b = c.chunk("<html lang=en><body><div>Same text here</div><script>v2()</script></body></html>").contentHash();
        String d = c.chunk("<html lang=en><body><p>Other text here</p></body></html>").contentHash();
        assertEquals(a, b);
        assertNotEquals(a, d);
    }

    @Test
    void tagsSpanningLinesDoNotLeak() {
        String html = "<html lang=en><body><h2>Private lessons</h2><a class=\"accordion\"\n data-toggle=\"collapse\"\n"
                + " href=\"#x\">For experienced riders</a><p>Book online.</p></body></html>";
        String text = new Chunker(50, 200).chunk(html).chunks().get(0).text();
        assertEquals("For experienced riders\nBook online.", text);
    }

    @Test
    void decodesEntities() {
        assertEquals("Kurse für Kinder & Erwachsene", Chunker.clean("Kurse f&uuml;r <b>Kinder</b> &amp; Erwachsene"));
    }
}
