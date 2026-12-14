package com.geomaster.core.scan;

import com.geomaster.core.TestcontainersConfiguration;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.FakeAdapter;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.tenant.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Reopening scans whose answers failed (scan-engine REQ-19..REQ-21), with fake engines. */
@Import({TestcontainersConfiguration.class, ScanRepairTest.Engines.class})
@SpringBootTest(properties = {
        "geomaster.providers.real-adapters=false",
        "geomaster.scan.worker.enabled=false",          // the test drives the queue
        "geomaster.scan.worker.max-attempts=3",
        "geomaster.scan.worker.backoff-base=0s",
        "geomaster.scan.worker.breaker-threshold=1000",
        "geomaster.providers.engines.openai.enabled=true",
        "geomaster.providers.engines.openai.model=fake-openai",
        "geomaster.providers.engines.openai.prices.version=test",
        "geomaster.providers.engines.openai.prices.input-per-million-usd=1",
        "geomaster.providers.engines.openai.prices.output-per-million-usd=1",
        "geomaster.providers.engines.openai.prices.per-thousand-searches-usd=10"})
class ScanRepairTest {

    static final Map<Engine, Function<AnswerRequest, ProviderAnswer>> BEHAVIOUR = new ConcurrentHashMap<>();

    @TestConfiguration
    static class Engines {
        @Bean
        ProviderAdapter fakeOpenAi() {
            return new FakeAdapter(Engine.OPENAI,
                    req -> BEHAVIOUR.getOrDefault(Engine.OPENAI, r -> FakeAdapter.defaultAnswer(Engine.OPENAI, r)).apply(req));
        }
    }

    @Autowired
    ScanWorker worker;

    @Autowired
    ScanRepairer repairer;

    @Autowired
    ScanReadRepository reads;

    @Autowired
    JdbcClient db;

    record Fixture(UUID account, UUID project, UUID scan, UUID prompt) {}

    @BeforeEach
    void reset() {
        BEHAVIOUR.clear();
        db.sql("DELETE FROM scan").update();
        db.sql("DELETE FROM llm_call").update();
    }

    Fixture fixture() {
        UUID account = db.sql("INSERT INTO account (name) VALUES ('r') RETURNING id").query(UUID.class).single();
        UUID project = db.sql("INSERT INTO project (account_id, domain, country) VALUES (:a, :d, 'CH') RETURNING id")
                .param("a", account).param("d", UUID.randomUUID() + ".ch").query(UUID.class).single();
        UUID prompt = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', 'reviews') RETURNING id")
                .param("a", account).param("p", project).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, :t)")
                .param("pr", prompt).param("a", account).param("t", "Q " + UUID.randomUUID()).update();
        return new Fixture(account, project, newScan(account, project), prompt);
    }

    UUID newScan(UUID account, UUID project) {
        return db.sql("INSERT INTO scan (account_id, project_id, trigger, samples) VALUES (:a, :p, 'manual', 2) RETURNING id")
                .param("a", account).param("p", project).query(UUID.class).single();
    }

    void unit(Fixture f, Engine engine, int sample) {
        db.sql("""
                INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample)
                VALUES (:a, :s, :p, 1, :e, 'de', :n)
                """).param("a", f.account()).param("s", f.scan()).param("p", f.prompt())
                .param("e", engine.id()).param("n", sample).update();
        db.sql("UPDATE scan SET units_total = units_total + 1 WHERE id = :s").param("s", f.scan()).update();
    }

    void drain() {
        for (int i = 0; i < 20 && worker.drainOnce(Engine.OPENAI) > 0; i++) {
            // until idle
        }
    }

    /** One answer done, one failed for good (out of credits): the scan ends partial. */
    Fixture partialScan() {
        Fixture f = fixture();
        unit(f, Engine.OPENAI, 1);
        unit(f, Engine.OPENAI, 2);
        AtomicInteger calls = new AtomicInteger();
        BEHAVIOUR.put(Engine.OPENAI, req -> {
            if (calls.incrementAndGet() == 1) {
                return FakeAdapter.defaultAnswer(Engine.OPENAI, req);
            }
            throw ProviderException.fromStatus(400, "credit balance too low", null);
        });
        drain();
        assertEquals("partial", scan(f).get("status"));
        BEHAVIOUR.clear(); // credits topped up
        return f;
    }

    Map<String, Object> scan(Fixture f) {
        return db.sql("""
                SELECT status, units_done, units_failed, repair_attempts, finished_at, analysed_at, cost_chf,
                       extraction_cost_chf, status_reason
                FROM scan WHERE id = :s
                """).param("s", f.scan()).query().singleRow();
    }

    void finishedAgo(Fixture f, String interval) {
        db.sql("UPDATE scan SET finished_at = now() - CAST(:i AS interval) WHERE id = :s")
                .param("i", interval).param("s", f.scan()).update();
    }

    @Test
    void failedAnswersAreRetriedAfterTheSpacingAndTheScanCompletes() {
        Fixture f = partialScan();

        assertEquals(0, repairer.repairDue(), "too soon: the first repair waits 30 minutes");
        finishedAgo(f, "31 minutes");
        assertEquals(1, repairer.repairDue());

        Map<String, Object> reopened = scan(f);
        assertEquals("running", reopened.get("status"));
        assertEquals(0, ((Number) reopened.get("units_failed")).intValue());
        assertNull(reopened.get("finished_at"));
        assertEquals(0, db.sql("SELECT attempts FROM scan_unit WHERE scan_id = :s AND status = 'pending'")
                .param("s", f.scan()).query(Integer.class).single(), "fresh attempts");

        drain();
        Map<String, Object> done = scan(f);
        assertEquals("completed", done.get("status"), "the last retried unit closes the scan again");
        assertEquals(2, ((Number) done.get("units_done")).intValue());
        assertEquals(0, ((Number) done.get("units_failed")).intValue());
        assertNull(done.get("status_reason"));
        assertEquals(1, ((Number) done.get("repair_attempts")).intValue());
        assertEquals(0, repairer.repairDue(), "nothing left to repair");
    }

    @Test
    void reopeningAnAnalysedScanUndoesItsAnalysisWithoutDoubleCountingCost() {
        Fixture f = partialScan();
        BigDecimal answers = (BigDecimal) scan(f).get("cost_chf");
        db.sql("""
                UPDATE scan SET analysed_at = now(), extraction_cost_chf = 0.5, cost_chf = cost_chf + 0.5,
                                answers_extracted = 1
                WHERE id = :s
                """).param("s", f.scan()).update();
        db.sql("INSERT INTO recommendation_run (account_id, project_id, scan_id, status) VALUES (:a, :p, :s, 'done')")
                .param("a", f.account()).param("p", f.project()).param("s", f.scan()).update();

        repairer.retryNow(f.scan(), f.account());

        Map<String, Object> s = scan(f);
        assertNull(s.get("analysed_at"), "re-analysed once the retried answers finish");
        assertEquals(0, answers.compareTo((BigDecimal) s.get("cost_chf")), "extraction cost taken out; the analyser adds it back");
        assertEquals(0, ((BigDecimal) s.get("extraction_cost_chf")).signum());
        assertEquals(0, db.sql("SELECT count(*) FROM recommendation_run WHERE scan_id = :s")
                .param("s", f.scan()).query(Integer.class).single(), "recommendations regenerate");
    }

    @Test
    void automaticRepairsStopAfterTheCapAndSkipBusyProjects() {
        Fixture f = partialScan();
        finishedAgo(f, "2 days");
        db.sql("UPDATE scan SET repair_attempts = 4 WHERE id = :s").param("s", f.scan()).update();
        assertEquals(0, repairer.repairDue(), "capped");

        db.sql("UPDATE scan SET repair_attempts = 0 WHERE id = :s").param("s", f.scan()).update();
        UUID other = newScan(f.account(), f.project()); // queued: one active scan per project
        assertEquals(0, repairer.repairDue(), "another scan of the project is active");
        ScanRefusedException busy = assertThrows(ScanRefusedException.class, () -> repairer.retryNow(f.scan(), f.account()));
        assertEquals(ScanRefusedException.Reason.ALREADY_ACTIVE, busy.reason());

        db.sql("DELETE FROM scan WHERE id = :s").param("s", other).update();
        assertEquals(1, repairer.repairDue());
    }

    @Test
    void failuresOnADisabledEngineAndCleanScansAreLeftAlone() {
        Fixture f = fixture();
        unit(f, Engine.CLAUDE, 1); // claude is not enabled in this test: nobody would serve it
        db.sql("UPDATE scan_unit SET status = 'failed', finished_at = now() WHERE scan_id = :s").param("s", f.scan()).update();
        db.sql("UPDATE scan SET status = 'failed', units_failed = 1, finished_at = now() - interval '1 day' WHERE id = :s")
                .param("s", f.scan()).update();
        assertEquals(0, repairer.repairDue());
        ScanRefusedException none = assertThrows(ScanRefusedException.class, () -> repairer.retryNow(f.scan(), f.account()));
        assertEquals(ScanRefusedException.Reason.NOTHING_TO_RETRY, none.reason());
        assertFalse("running".equals(scan(f).get("status")));
    }

    /** Both answers fail because the provider account has no credit (REQ-22). */
    Fixture outOfCreditScan() {
        Fixture f = fixture();
        unit(f, Engine.OPENAI, 1);
        unit(f, Engine.OPENAI, 2);
        BEHAVIOUR.put(Engine.OPENAI, req -> {
            throw ProviderException.outOfCredit("openai insufficient_quota", null);
        });
        drain();
        assertEquals("failed", scan(f).get("status"));
        return f;
    }

    String retryState(Fixture f) {
        return TenantContext.supply(new TenantContext.Tenant(null, f.account(), null),
                () -> reads.find(f.scan()).orElseThrow().retry());
    }

    @Test
    void answersThatFailedForLackOfCreditWaitForTheProviderAndSpendNoRepairs() {
        Fixture f = outOfCreditScan();
        assertEquals(2, db.sql("SELECT count(*) FROM scan_unit WHERE scan_id = :s AND fail_kind = 'provider_credit'")
                .param("s", f.scan()).query(Integer.class).single());
        finishedAgo(f, "2 days");

        assertEquals(0, repairer.repairDue(), "the engine has not answered since: retrying would fail again");
        assertEquals(0, ((Number) scan(f).get("repair_attempts")).intValue());
        assertEquals("waiting_for_provider", retryState(f));

        db.sql("UPDATE scan_unit SET finished_at = now() - interval '25 hours' WHERE scan_id = :s").param("s", f.scan()).update();
        assertEquals(1, repairer.repairDue(), "one probe a day");
        drain();
        assertEquals("failed", scan(f).get("status"), "still no credit");
        assertEquals(0, ((Number) scan(f).get("repair_attempts")).intValue());
        assertEquals(0, repairer.repairDue(), "the next probe is a day away");

        // The engine answers something else (credit is back): the waiting answers are reopened, even
        // on a scan whose ordinary repairs are used up, and without counting as one.
        BEHAVIOUR.clear();
        db.sql("UPDATE scan SET repair_attempts = 4 WHERE id = :s").param("s", f.scan()).update();
        db.sql("""
                INSERT INTO llm_call (cache_key, engine, model, locale, prompt_sha256, answer_text, cost_chf, price_version, latency_ms)
                VALUES ('k', 'openai', 'fake-openai', 'de', repeat('0', 64), 'ok', 0, 'test', 1)
                """).update();
        assertEquals(1, repairer.repairDue());
        drain();

        Map<String, Object> done = scan(f);
        assertEquals("completed", done.get("status"));
        assertEquals(4, ((Number) done.get("repair_attempts")).intValue());
        assertEquals("none", retryState(f));
    }

    @Test
    void retryStateSaysWhatTheRepairerWillDo() {
        Fixture f = partialScan();
        assertEquals("scheduled", retryState(f));
        db.sql("UPDATE scan SET repair_attempts = 4 WHERE id = :s").param("s", f.scan()).update();
        assertEquals("stopped", retryState(f), "repairs used up");
        db.sql("UPDATE scan SET repair_attempts = 0, created_at = now() - interval '8 days' WHERE id = :s")
                .param("s", f.scan()).update();
        assertEquals("stopped", retryState(f), "too old to repair");
    }
}
