package com.geomaster.core.notifications;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.score.ScoreSnapshotJob;
import com.geomaster.core.score.ScoreTestSupport;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The outbox over a real Postgres: who is told, when, and only once (notifications T1). */
class NotificationWorkerTest extends ScoreTestSupport {

    @Autowired
    NotificationRepository outbox;

    @Autowired
    ScoreSnapshotJob scores;

    final List<UUID> sent = new ArrayList<>();
    NotificationSender.Outcome answer = NotificationSender.Outcome.sent();
    NotificationWorker worker;

    @BeforeEach
    void worker() {
        // The database is shared: what other tests left behind is old news to this worker.
        db.sql("UPDATE scan SET finished_at = now() - interval '2 days' WHERE account_id <> :a AND finished_at IS NOT NULL")
                .param("a", s.accountId()).update();
        db.sql("DELETE FROM notification").update();
        worker = new NotificationWorker(outbox, id -> {
            sent.add(id);
            return answer;
        }, NotificationProperties.defaults(), new WorkSignal(), new JobsProperties(null));
    }

    /** An analysed scan with a score that finished {@code hoursAgo}; its recommendations are not generated yet. */
    UUID scored(int hoursAgo) {
        UUID scan = scan("completed", true);
        mention(scan, unit(scan, "openai", 1, "done", "ext-2"), 1, own, 1);
        while (scores.computePending(50) > 0) { }
        db.sql("UPDATE scan SET finished_at = now() - make_interval(hours => :h) WHERE id = :s")
                .param("h", hoursAgo).param("s", scan).update();
        return scan;
    }

    void recommended(UUID scan) {
        db.sql("INSERT INTO recommendation_run (account_id, project_id, scan_id, status) VALUES (:a, :p, :s, 'done')")
                .param("a", s.accountId()).param("p", project).param("s", scan).update();
    }

    UUID failed(int createdHoursAgo) {
        UUID scan = scan("failed", false);
        db.sql("UPDATE scan SET created_at = now() - make_interval(hours => :h), finished_at = now() WHERE id = :s")
                .param("h", createdHoursAgo).param("s", scan).update();
        return scan;
    }

    List<Map<String, Object>> rows() {
        return db.sql("SELECT * FROM notification WHERE account_id = :a ORDER BY created_at, id")
                .param("a", s.accountId()).query().listOfRows();
    }

    @Test
    void aFinishedScanIsAnnouncedOnceToEveryMemberWhenItsRecommendationsAreReady() {
        UUID member = newUser();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", s.accountId()).param("u", member).update();
        UUID scan = scored(0);
        worker.runOnce();
        assertEquals(List.of(), rows(), "recommendations are still being written");

        recommended(scan);
        worker.runOnce();
        worker.runOnce();

        assertEquals(2, rows().size());
        assertEquals(2, sent.size());
        rows().forEach(r -> {
            assertEquals("scan_finished", r.get("kind"));
            assertEquals("sent", r.get("status"));
            assertEquals(scan, r.get("scan_id"));
        });

        // A repair deletes the snapshot and the run and builds them again: same scan, no second email.
        db.sql("DELETE FROM recommendation_run WHERE scan_id = :s").param("s", scan).update();
        recommended(scan);
        worker.runOnce();
        assertEquals(2, sent.size());
    }

    @Test
    void everyRecipientGetsAnUnsubscribeTokenAndKeepsTheirChoices() throws Exception {
        mvc.perform(patch("/v1/users/me/notifications").header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"weeklySummary\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scanEmails").value(true))
                .andExpect(jsonPath("$.weeklySummary").value(false));
        UUID member = newUser();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", s.accountId()).param("u", member).update();
        recommended(scored(0));
        worker.runOnce();

        assertEquals(2, sent.size());
        assertEquals(2, db.sql("SELECT count(DISTINCT unsubscribe_token) FROM notification_preference WHERE user_id IN (:u, :m) AND scan_emails")
                .param("u", s.userId()).param("m", member).query(Integer.class).single());
        assertFalse(db.sql("SELECT weekly_summary FROM notification_preference WHERE user_id = :u")
                .param("u", s.userId()).query(Boolean.class).single());

        mvc.perform(patch("/v1/users/me/notifications").header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"scanEmails\":false}"))
                .andExpect(jsonPath("$.scanEmails").value(false))
                .andExpect(jsonPath("$.weeklySummary").value(false));
        mvc.perform(patch("/v1/users/me/notifications").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingRecommendationsHoldTheEmailBackForHalfAnHourAtMost() {
        UUID scan = scored(0);
        db.sql("UPDATE scan SET analysed_at = now() - interval '31 minutes' WHERE id = :s").param("s", scan).update();
        worker.runOnce();
        assertEquals(1, sent.size());
    }

    @Test
    void oldScansAndPeopleWhoOptedOutAreLeftAlone() {
        recommended(scored(25));
        worker.runOnce();
        assertEquals(List.of(), rows());

        db.sql("INSERT INTO notification_preference (user_id, scan_emails) VALUES (:u, false)").param("u", s.userId()).update();
        recommended(scored(1));
        failed(4);
        worker.runOnce();
        assertEquals(List.of(), rows());
    }

    @Test
    void failingScansGiveOneNoticeAWeekHoweverOftenTheyAreRetried() {
        failed(2);
        worker.runOnce();
        assertEquals(List.of(), rows(), "retries may still save it");

        failed(5);
        failed(4);
        worker.runOnce();
        failed(4);
        worker.runOnce();
        assertEquals(1, rows().size());
        assertEquals("scan_failed", rows().getFirst().get("kind"));
    }

    @Test
    void aLaterScanThatWorkedCancelsTheFailureNotice() {
        failed(6);
        UUID ok = scored(1);
        worker.runOnce();
        assertTrue(rows().stream().noneMatch(r -> r.get("kind").equals("scan_failed")), ok + " worked");
    }

    @Test
    void aFailedDeliveryIsRetriedWithBackoffAndGivenUpAfterFiveAttempts() {
        recommended(scored(0));
        answer = NotificationSender.Outcome.retry("HTTP 503");
        worker.runOnce();
        worker.runOnce();
        assertEquals(1, sent.size(), "waits before trying again");
        assertEquals("pending", rows().getFirst().get("status"));

        for (int i = 0; i < 6; i++) {
            db.sql("UPDATE notification SET next_attempt_at = now()").update();
            worker.runOnce();
        }
        assertEquals(5, sent.size());
        assertEquals("failed", rows().getFirst().get("status"));
        assertEquals("HTTP 503", rows().getFirst().get("last_error"));
    }

    @Test
    void nothingLeftToSendIsSkippedAndDayOldNewsIsDropped() {
        recommended(scored(0));
        answer = NotificationSender.Outcome.gone();
        worker.runOnce();
        assertEquals("skipped", rows().getFirst().get("status"));

        db.sql("UPDATE notification SET status = 'pending', created_at = now() - interval '25 hours'").update();
        worker.runOnce();
        assertEquals("failed", rows().getFirst().get("status"));
        assertEquals(1, sent.size());
    }

    @Test
    void anExpiredLeaseIsClaimedAgainAndItsOldHolderCannotCloseIt() {
        recommended(scored(0));
        outbox.enqueueFinished();
        var first = outbox.claim(10, Duration.ofMinutes(5)).getFirst();
        assertEquals(List.of(), outbox.claim(10, Duration.ofMinutes(5)));

        db.sql("UPDATE notification SET locked_until = now() - interval '1 second'").update();
        var second = outbox.claim(10, Duration.ofMinutes(5)).getFirst();
        assertEquals(2, second.attempt());
        assertFalse(outbox.finish(first, "sent", null));
        assertTrue(outbox.finish(second, "sent", null));
    }

    @Test
    void theSenderPostsOnlyTheIdAndReadsTheStatus() throws Exception {
        AtomicInteger status = new AtomicInteger(204);
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        web.createContext("/api/notifications/deliver", x -> {
            body.set(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            x.sendResponseHeaders(status.get(), -1);
            x.close();
        });
        web.start();
        URI url = URI.create("http://127.0.0.1:" + web.getAddress().getPort());
        var sender = new HttpNotificationSender(HttpClient.newHttpClient(), url, Duration.ofSeconds(5));
        UUID id = UUID.randomUUID();
        assertEquals(NotificationSender.Result.SENT, sender.send(id).result());
        assertEquals("{\"id\":\"" + id + "\"}", body.get());
        status.set(410);
        assertEquals(NotificationSender.Result.GONE, sender.send(id).result());
        status.set(500);
        assertEquals(new NotificationSender.Outcome(NotificationSender.Result.RETRY, "HTTP 500"), sender.send(id));
        web.stop(0);
        assertEquals(NotificationSender.Result.RETRY, sender.send(id).result());
    }
}
