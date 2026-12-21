package com.geomaster.core.audit;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.rag.GuardedFetcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Queue, claim, retries and stored results over a real Postgres (web-audit T2, REQ-2, REQ-4, REQ-5, REQ-7). */
class AuditWorkerTest extends ApiTestSupport {

    private static final String HOME = "<html><body><p>" + "Snowboard Kurs ".repeat(80) + "</p></body></html>";

    @Autowired
    AuditRepository audits;

    /** A site that answers the home page with {@code homeStatus} and 404 for everything else. */
    private static WebAuditor site(int homeStatus, AtomicInteger homeRequests) {
        return new WebAuditor((uri, host, max) -> {
            if (!uri.getPath().equals("/")) {
                return new GuardedFetcher.Result(false, uri, 404, "", "", "http_404");
            }
            homeRequests.incrementAndGet();
            return homeStatus == 200 ? new GuardedFetcher.Result(true, uri, 200, "text/html", HOME, null)
                    : new GuardedFetcher.Result(false, uri, homeStatus, "", "", "http_" + homeStatus);
        });
    }

    /** Fast retries so a test can drain them; lease long enough not to expire mid-test. */
    private static final AuditProperties PROPS = new AuditProperties(false, Duration.ofDays(6), null, null, 50,
            Duration.ofMinutes(2), 3, null);

    private UUID project(Session s, String domain) throws Exception {
        return idOf(createProject(s, "{\"domain\":\"" + domain + "\",\"languages\":[\"de\"],\"country\":\"CH\"}"));
    }

    private String status(UUID project) {
        return db.sql("SELECT status FROM web_audit WHERE project_id = :p ORDER BY created_at DESC LIMIT 1")
                .param("p", project).query(String.class).single();
    }

    /** Only this test's project: other tests' projects may be queued too. */
    private void drainUntilIdle(AuditWorker worker, UUID project) {
        for (int i = 0; i < 5 && db.sql("SELECT count(*) FROM web_audit WHERE project_id = :p AND status IN ('queued','running')")
                .param("p", project).query(Integer.class).single() > 0; i++) {
            db.sql("UPDATE web_audit SET next_attempt_at = now() WHERE project_id = :p AND status = 'queued'")
                    .param("p", project).update();
            worker.drainOnce();
        }
    }

    @Test
    void aNewProjectIsQueuedOnceAuditedAndNotQueuedAgainWithinMaxAge() throws Exception {
        UUID p = project(signIn(), "audit-ok-" + UUID.randomUUID().toString().substring(0, 8) + ".ch");
        AuditWorker worker = new AuditWorker(audits, site(200, new AtomicInteger()), PROPS, new WorkSignal(), new JobsProperties(null));

        queueOnly(p);
        queueOnly(p);
        assertThat(db.sql("SELECT count(*) FROM web_audit WHERE project_id = :p").param("p", p).query(Integer.class).single())
                .isEqualTo(1);

        drainUntilIdle(worker, p);
        assertThat(status(p)).isEqualTo("done");
        var row = db.sql("SELECT version, score, jsonb_array_length(checks) AS n, checks->0->>'outcome' AS first FROM web_audit WHERE project_id = :p")
                .param("p", p).query().singleRow();
        assertThat(row.get("version")).isEqualTo("audit-1");
        assertThat(row.get("n")).isEqualTo(6);
        assertThat(row.get("first")).isEqualTo("pass"); // ai_bots: robots.txt 404 allows every bot

        queueOnly(p);
        assertThat(db.sql("SELECT count(*) FROM web_audit WHERE project_id = :p").param("p", p).query(Integer.class).single())
                .isEqualTo(1);
    }

    @Test
    void aServerErrorIsRetriedThenFails() throws Exception {
        UUID p = project(signIn(), "audit-down-" + UUID.randomUUID().toString().substring(0, 8) + ".ch");
        AtomicInteger requests = new AtomicInteger();
        AuditWorker worker = new AuditWorker(audits, site(503, requests), PROPS, new WorkSignal(), new JobsProperties(null));
        queueOnly(p);
        drainUntilIdle(worker, p);

        assertThat(requests.get()).isEqualTo(3);
        var row = db.sql("SELECT status, reason, score FROM web_audit WHERE project_id = :p").param("p", p).query().singleRow();
        assertThat(row.get("status")).isEqualTo("failed");
        assertThat(row.get("reason")).isEqualTo("home_http_503");
        assertThat(row.get("score")).isNull();
    }

    @Test
    void aNotFoundHomeFailsAtOnce() throws Exception {
        UUID p = project(signIn(), "audit-404-" + UUID.randomUUID().toString().substring(0, 8) + ".ch");
        AtomicInteger requests = new AtomicInteger();
        AuditWorker worker = new AuditWorker(audits, site(404, requests), PROPS, new WorkSignal(), new JobsProperties(null));
        queueOnly(p);
        drainUntilIdle(worker, p);
        assertThat(requests.get()).isEqualTo(1);
        assertThat(status(p)).isEqualTo("failed");
    }

    @Test
    void aWorkerThatLostItsLeaseCannotWrite() throws Exception {
        UUID p = project(signIn(), "audit-lease-" + UUID.randomUUID().toString().substring(0, 8) + ".ch");
        // A free account measures one language; add a second to check the claim lists them all.
        db.sql("INSERT INTO project_language (project_id, locale) VALUES (:p, 'en')").param("p", p).update();
        queueOnly(p);
        AuditRepository.Job job = audits.claim(50, Duration.ofMinutes(2), 3).stream()
                .filter(j -> j.projectId().equals(p)).findFirst().orElseThrow();
        assertThat(job.locales()).containsExactly("de", "en");
        AuditRepository.Job stale = new AuditRepository.Job(job.id(), job.accountId(), job.projectId(), job.domain(),
                job.locales(), job.attempt() - 1);
        assertThat(audits.fail(stale, "x")).isFalse();
        assertThat(audits.fail(job, "x")).isTrue();
    }

    /**
     * Sweep every project (other tests' too: the database is shared), then keep only this project's
     * audit so the drains below claim nothing else.
     */
    private void queueOnly(UUID project) {
        audits.enqueueStale(PROPS.maxAge(), 100_000);
        db.sql("DELETE FROM web_audit WHERE project_id <> :p AND status IN ('queued', 'running')").param("p", project).update();
    }
}
