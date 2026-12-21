package com.geomaster.core.jobs;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdleBackoffTest {

    final IdleBackoff backoff = new IdleBackoff(Duration.ofSeconds(2), Duration.ofSeconds(15));

    @Test
    void doublesWhileIdleUpToTheCeiling() {
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(2));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(4));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(8));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(15));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(15));
    }

    @Test
    void workResetsToTheBase() {
        backoff.next(false);
        backoff.next(false);
        backoff.next(false);
        assertThat(backoff.next(true)).isEqualTo(Duration.ofSeconds(2));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(2));
        assertThat(backoff.next(false)).isEqualTo(Duration.ofSeconds(4));
    }

    @Test
    void rejectsACeilingBelowTheBase() {
        assertThatThrownBy(() -> new IdleBackoff(Duration.ofMinutes(1), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ceilingIsNeverBelowAQueueBase() {
        JobsProperties props = new JobsProperties(Duration.ofMinutes(15));
        assertThat(props.ceilingFor(Duration.ofSeconds(5))).isEqualTo(Duration.ofMinutes(15));
        assertThat(props.ceilingFor(Duration.ofHours(1))).isEqualTo(Duration.ofHours(1));
        assertThat(new JobsProperties(null).idleCeiling()).isEqualTo(Duration.ofMinutes(15));
    }
}
