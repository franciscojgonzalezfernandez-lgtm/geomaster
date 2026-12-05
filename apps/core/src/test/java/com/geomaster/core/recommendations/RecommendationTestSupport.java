package com.geomaster.core.recommendations;

import com.geomaster.core.score.ScoreSnapshotJob;
import com.geomaster.core.score.ScoreTestSupport;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;


/** Seeds analysed scans with a rival leading how-to answers, and reads recommendation rows. */
abstract class RecommendationTestSupport extends ScoreTestSupport {

    static final String FAQ = "create_faq:de:topic=how_to";

    @Autowired
    RecommendationJob job;

    @Autowired
    ScoreSnapshotJob scores;

    UUID rival;
    UUID howTo;

    UUID prompt(String topic) {
        UUID p = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', :t) RETURNING id")
                .param("a", s.accountId()).param("p", project).param("t", topic).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, 'Wie?')")
                .param("pr", p).param("a", s.accountId()).update();
        return p;
    }

    /** An analysed scan: {@code named} pricing answers naming the brand first, {@code lost} how-to answers led by a rival. */
    UUID seededScan(int named, int lost) {
        UUID pricing = prompt;
        UUID scan = scan("completed", true);
        for (int i = 0; i < named; i++) {
            prompt = pricing;
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, own, 1);
            citation(scan, u, "https://ride-flumserberg.ch/" + i, "ride-flumserberg.ch", "own", own);
        }
        for (int i = 0; i < lost; i++) {
            prompt = howTo;
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, rival, 1);
            db.sql("UPDATE llm_call SET answer_text = :t WHERE id = (SELECT llm_call_id FROM scan_unit WHERE id = :u)")
                    .param("t", "Zum Snowboarden lernen empfehle ich Snowboard Heroes in Flumserberg, mit Kursen ab 9 Uhr.")
                    .param("u", u.id()).update();
        }
        prompt = pricing;
        return scan;
    }

    void sweep() {
        while (scores.computePending(50) > 0) { }
        while (job.runPending(50) > 0) { }
    }

    Map<String, Object> rec(String key) {
        return db.sql("SELECT * FROM recommendation WHERE project_id = :p AND key = :k")
                .param("p", project).param("k", key).query().singleRow();
    }

    List<String> keys() {
        return db.sql("SELECT key FROM recommendation WHERE project_id = :p ORDER BY key")
                .param("p", project).query(String.class).list();
    }

    Map<String, Object> runOf(UUID scan) {
        return db.sql("SELECT * FROM recommendation_run WHERE scan_id = :s").param("s", scan).query().singleRow();
    }

    void setUpBrands() {
        rival = competitor("Snowboard Heroes", false);
        howTo = prompt("how_to");
    }
}
