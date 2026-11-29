package com.geomaster.core.extraction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The extractor eval's output cache survives a write and read unchanged. Free. */
class ExtractorEvalCacheTest {

    @Test
    void cachedExtractionsRoundTrip(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("nested/fp.jsonl");
        ExtractorEval.CachedExtraction a = new ExtractorEval.CachedExtraction("de-1", ExtractorEval.sha256("Antwort"),
                List.of(new ExtractedBrand(1, "Ride Flumserberg", "rideflumserberg.ch", "positive", true, "Ride Flumserberg"),
                        new ExtractedBrand(2, "Snowtrex", null, "neutral", false, "über Snowtrex")), 1);
        ExtractorEval.CachedExtraction b = new ExtractorEval.CachedExtraction("en-2", ExtractorEval.sha256("Answer"), List.of(), 0);

        ExtractorEval.writeCache(file, Map.of(a.id(), a, b.id(), b));

        assertThat(ExtractorEval.readCache(file)).containsExactlyInAnyOrderEntriesOf(Map.of(a.id(), a, b.id(), b));
        assertThat(ExtractorEval.readCache(dir.resolve("missing.jsonl"))).isEmpty();
        assertThat(ExtractorEval.sha256("Antwort")).isNotEqualTo(ExtractorEval.sha256("Antwort "));
    }
}
