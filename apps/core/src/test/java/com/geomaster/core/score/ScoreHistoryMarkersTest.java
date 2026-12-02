package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Version markers between consecutive history points (geo-score REQ-14). */
class ScoreHistoryMarkersTest {

    static ScoreHistoryService.Versions v(String formula, String extractor, String resolver, String... models) {
        return new ScoreHistoryService.Versions(formula, extractor, resolver, Arrays.asList(models));
    }

    @Test
    void noMarkerWhileNothingChanges() {
        var same = v("geo-1-noT", "ext-2", "res-2", "gpt-x", "gem-x", null);
        assertThat(ScoreHistoryService.markers(List.of(same, same, same))).isEmpty();
        assertThat(ScoreHistoryService.markers(List.of())).isEmpty();
    }

    @Test
    void namesEveryChangeAtTheFirstPointWithTheNewVersions() {
        var a = v("geo-1-noT", "ext-2", "res-2", "gpt-x", "gem-x", null);
        var b = v("geo-1-noT", "ext-2", "res-2", "gpt-x", "gem-x", null);
        var c = v("geo-1", "ext-3", "res-3", "gpt-y", "gem-x", "claude-z");

        List<ScoreHistoryView.Marker> markers = ScoreHistoryService.markers(List.of(a, b, c));

        assertThat(markers).hasSize(1);
        assertThat(markers.getFirst().at()).isEqualTo(2);
        assertThat(markers.getFirst().changes()).containsExactly(
                new ScoreHistoryView.Change("formula", null, "geo-1-noT", "geo-1"),
                new ScoreHistoryView.Change("extractor", null, "ext-2", "ext-3"),
                new ScoreHistoryView.Change("resolver", null, "res-2", "res-3"),
                new ScoreHistoryView.Change("model", "openai", "gpt-x", "gpt-y"),
                new ScoreHistoryView.Change("model", "claude", null, "claude-z"));
    }
}
