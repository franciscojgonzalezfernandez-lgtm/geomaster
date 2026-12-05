package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Evidence excerpts stay verbatim and centre on the needle (recommendations REQ-7). */
class ExcerptsTest {

    static final String TEXT = "Für Anfänger gibt es mehrere Schulen. " + "Lorem ipsum dolor sit amet. ".repeat(10)
            + "Snowboard Heroes bietet Kurse am Wochenende an. " + "Weitere Details folgen hier. ".repeat(10);

    @Test
    void centresOnTheFirstNeedleFoundAndIsASubstring() {
        String e = Excerpts.around(TEXT, List.of("missing", "snowboard heroes"), 120);
        assertTrue(e.contains("Snowboard Heroes"), e);
        assertTrue(e.length() <= 120);
        assertTrue(TEXT.contains(e));
    }

    @Test
    void withoutANeedleTakesTheOpening() {
        String e = Excerpts.around(TEXT, List.of("nothing"), 100);
        assertTrue(e.startsWith("Für Anfänger"), e);
        assertTrue(TEXT.contains(e));
    }

    @Test
    void shortAndEmptyAnswers() {
        assertEquals("Kurz.", Excerpts.around("Kurz.", List.of("x"), 400));
        assertEquals("", Excerpts.around(null, List.of("x"), 400));
        assertEquals("", Excerpts.around("  ", List.of("x"), 400));
    }
}
