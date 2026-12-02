package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Small account-scoped reads behind the score endpoints (geo-score REQ-12, REQ-13, REQ-16). */
@Repository
public class ScoreReadRepository {

    /** A brand's current display name and kind (also for since-deleted competitors). */
    public record BrandName(String name, String kind) {
    }

    private final JdbcClient db;

    public ScoreReadRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean projectInAccount(UUID accountId, UUID projectId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM project WHERE id = :p AND account_id = :a)")
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    public boolean scanActive(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM scan
                               WHERE project_id = :p AND account_id = :a AND status IN ('queued', 'running'))
                """)
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    public Map<UUID, BrandName> brandNames(UUID accountId, Collection<UUID> ids) {
        Map<UUID, BrandName> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        db.sql("SELECT id, name, kind FROM brand WHERE account_id = :a AND id = ANY(CAST(:ids AS uuid[]))")
                .param("a", accountId).param("ids", ids.toArray(UUID[]::new))
                .query((rs, i) -> names.put(rs.getObject(1, UUID.class), new BrandName(rs.getString(2), rs.getString(3))))
                .list();
        return names;
    }
}
