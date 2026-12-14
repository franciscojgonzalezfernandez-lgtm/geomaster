package com.geomaster.core.onboarding;

import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** The business profile of a project (onboarding-agent REQ-18); every query is scoped to the current account. */
@Repository
public class ProfileRepository {

    /** {@code confirmedAt} is null while the profile is only inferred. */
    public record Stored(String brand, String category, String offering, String location, boolean siteRead,
                         OffsetDateTime confirmedAt) {
        PromptSuggester.Profile profile() {
            return new PromptSuggester.Profile(brand, category, offering, location);
        }
    }

    private static final String COLUMNS = "brand, category, offering, location, site_read, confirmed_at";

    private final JdbcClient db;

    public ProfileRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Stored> find(UUID projectId) {
        return db.sql("SELECT " + COLUMNS + " FROM project_profile WHERE project_id = :p AND account_id = :a")
                .param("p", projectId).param("a", TenantContext.accountId()).query(Stored.class).optional();
    }

    /** Never overwrites: a profile stored or confirmed while the model was answering wins. */
    public void insertInferred(UUID projectId, PromptSuggester.Profile p, boolean siteRead) {
        db.sql("""
                INSERT INTO project_profile (project_id, account_id, brand, category, offering, location, site_read)
                VALUES (:p, :a, :brand, :category, :offering, :location, :siteRead)
                ON CONFLICT (project_id) DO NOTHING
                """)
                .param("p", projectId).param("a", TenantContext.accountId())
                .param("brand", p.brand()).param("category", p.category()).param("offering", p.offering())
                .param("location", p.location()).param("siteRead", siteRead).update();
    }

    public Stored confirm(UUID projectId, PromptSuggester.Profile p) {
        return db.sql("""
                INSERT INTO project_profile AS pp (project_id, account_id, brand, category, offering, location, confirmed_at)
                VALUES (:p, :a, :brand, :category, :offering, :location, now())
                ON CONFLICT (project_id) DO UPDATE SET brand = excluded.brand, category = excluded.category,
                    offering = excluded.offering, location = excluded.location, confirmed_at = now(), updated_at = now()
                    WHERE pp.account_id = excluded.account_id
                RETURNING\s""" + COLUMNS)
                .param("p", projectId).param("a", TenantContext.accountId())
                .param("brand", p.brand()).param("category", p.category()).param("offering", p.offering())
                .param("location", p.location()).query(Stored.class).single();
    }
}
