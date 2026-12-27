package com.geomaster.core.freetool;

import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.freetool.FreeChecks.Outcome;
import com.geomaster.core.providers.Engine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Reuse, limits, guard and retention of anonymous checks over a real Postgres (free-tool REQ-9..REQ-11, REQ-16). */
class FreeChecksTest extends ApiTestSupport {

    private static final Instant NOW = Instant.parse("2031-05-10T12:00:00Z");

    @Autowired
    FreeCheckRepository repository;
    @Autowired
    PlatformTransactionManager tx;

    @BeforeEach
    void empty() {
        db.sql("DELETE FROM free_check").update();
    }

    private FreeChecks at(Instant now, int client, int domain, int day, boolean allowed) {
        BudgetGuard guard = new BudgetGuard() {
            @Override
            public Decision allowScan(UUID accountId, String planId) {
                return Decision.allow();
            }

            @Override
            public Decision allowFreeTool() {
                return allowed ? Decision.allow() : Decision.refuse("free_tool_paused");
            }
        };
        return new FreeChecks(repository, new FreeToolProperties(client, domain, day, null), guard,
                new TransactionTemplate(tx), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static FreeChecks.Request request(String domain, Engine engine, String client) {
        return new FreeChecks.Request(domain, engine, "de", "CH", client);
    }

    private static UUID created(Outcome o) {
        assertThat(o).isInstanceOf(Outcome.Created.class);
        return ((Outcome.Created) o).id();
    }

    private void status(UUID id, String status) {
        db.sql("UPDATE free_check SET status = :s WHERE id = :id").param("s", status).param("id", id).update();
    }

    @Test
    void sameCheckIsReusedForADayEvenWhenPausedOrOverTheLimit() {
        UUID id = created(at(NOW, 1, 1, 1, true).start(request("a.ch", Engine.OPENAI, "c1")));
        status(id, "done");

        Instant later = NOW.plus(Duration.ofHours(23));
        assertThat(at(later, 1, 1, 1, false).start(request("a.ch", Engine.OPENAI, "c2"))).isEqualTo(new Outcome.Reused(id));
        // Another engine is another check.
        assertThat(at(later, 9, 9, 9, false).start(request("a.ch", Engine.GEMINI, "c2")))
                .isEqualTo(new Outcome.Refused("free_tool_paused"));
        created(at(NOW.plus(Duration.ofHours(25)), 1, 1, 1, true).start(request("a.ch", Engine.OPENAI, "c1")));
    }

    @Test
    void failedAndTimedOutChecksAreNotReused() {
        UUID failed = created(at(NOW, 9, 9, 9, true).start(request("a.ch", Engine.OPENAI, "c1")));
        assertThat(at(NOW.plusSeconds(60), 9, 9, 9, true).start(request("a.ch", Engine.OPENAI, "c1")))
                .isEqualTo(new Outcome.Reused(failed)); // a double click waits for the open one
        status(failed, "failed");
        UUID stuck = created(at(NOW.plusSeconds(61), 9, 9, 9, true).start(request("a.ch", Engine.OPENAI, "c1")));
        assertThat(created(at(NOW.plusSeconds(61 + 91), 9, 9, 9, true).start(request("a.ch", Engine.OPENAI, "c1"))))
                .isNotEqualTo(stuck);
    }

    @Test
    void limitsPerClientDomainAndDay() {
        created(at(NOW, 2, 2, 4, true).start(request("a.ch", Engine.OPENAI, "c1")));
        created(at(NOW, 2, 2, 4, true).start(request("a.ch", Engine.GEMINI, "c1")));
        assertThat(at(NOW, 2, 2, 4, true).start(request("b.ch", Engine.OPENAI, "c1"))).isEqualTo(new Outcome.Refused("client_limit"));
        assertThat(at(NOW, 2, 2, 4, true).start(request("a.ch", Engine.CLAUDE, "c2"))).isEqualTo(new Outcome.Refused("domain_limit"));
        created(at(NOW, 2, 2, 4, true).start(request("b.ch", Engine.OPENAI, "c2")));
        created(at(NOW, 2, 2, 4, true).start(request("c.ch", Engine.OPENAI, "c3")));
        assertThat(at(NOW, 2, 2, 4, true).start(request("d.ch", Engine.OPENAI, "c4"))).isEqualTo(new Outcome.Refused("daily_limit"));
        // The window rolls: a day later everyone may start again.
        created(at(NOW.plus(Duration.ofHours(25)), 2, 2, 4, true).start(request("b.ch", Engine.OPENAI, "c1")));
    }

    @Test
    void parallelStartsCannotPassTheLimitTogether() throws Exception {
        FreeChecks checks = at(NOW, 3, 99, 99, true);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Callable<Outcome>> starts = IntStream.range(0, 8)
                    .<Callable<Outcome>>mapToObj(i -> () -> checks.start(request("p" + i + ".ch", Engine.OPENAI, "c1"))).toList();
            long started = 0;
            for (var f : pool.invokeAll(starts)) {
                started += f.get() instanceof Outcome.Created ? 1 : 0;
            }
            assertThat(started).isEqualTo(3);
        }
    }

    @Test
    void clientKeysAreForgottenAfterTwoDaysAndChecksAfterNinety() {
        UUID id = created(at(NOW, 9, 9, 9, true).start(request("a.ch", Engine.OPENAI, "c1")));
        created(at(NOW.plus(Duration.ofHours(49)), 9, 9, 9, true).start(request("b.ch", Engine.OPENAI, "c1")));
        assertThat(db.sql("SELECT client_key IS NULL FROM free_check WHERE id = :id").param("id", id).query(Boolean.class).single()).isTrue();
        created(at(NOW.plus(Duration.ofDays(91)), 9, 9, 9, true).start(request("c.ch", Engine.OPENAI, "c1")));
        assertThat(db.sql("SELECT count(*) FROM free_check WHERE id = :id").param("id", id).query(Integer.class).single()).isZero();
    }
}
