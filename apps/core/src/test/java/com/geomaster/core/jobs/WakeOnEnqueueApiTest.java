package com.geomaster.core.jobs;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Work queued through the API wakes its idle poller at once (idle-database REQ-4). */
class WakeOnEnqueueApiTest extends ApiTestSupport {

    @Autowired
    WorkSignal signal;

    void forget(String... queues) throws Exception {
        for (String q : queues) {
            signal.await(q, Duration.ZERO);
        }
    }

    @Test
    void aNewProjectWakesTheAuditAndIndexSweepsAndAManualAuditWakesTheAuditPoller() throws Exception {
        Session s = signIn();
        forget(WorkSignal.AUDIT_SWEEP, WorkSignal.INDEX_SWEEP, WorkSignal.AUDIT);

        UUID p = idOf(createProject(s, "{\"domain\":\"wake-" + UUID.randomUUID().toString().substring(0, 8)
                + ".ch\",\"languages\":[\"de\"],\"country\":\"CH\"}"));

        assertTrue(signal.await(WorkSignal.AUDIT_SWEEP, Duration.ofSeconds(1)), "audit sweep");
        assertTrue(signal.await(WorkSignal.INDEX_SWEEP, Duration.ofSeconds(1)), "index sweep");

        mvc.perform(post("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isAccepted());
        assertTrue(signal.await(WorkSignal.AUDIT, Duration.ofSeconds(1)), "audit poller");
    }
}
