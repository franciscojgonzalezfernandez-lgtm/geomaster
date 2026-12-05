package com.geomaster.core.onboarding;

import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Prompt pack runs (onboarding-agent REQ-24..REQ-27); every query is scoped to the current account. */
@Repository
public class PromptPackRepository {

    public record Run(UUID id, UUID projectId, String status, int promptsCreated, UUID scanId, String error,
                      OffsetDateTime createdAt, OffsetDateTime finishedAt) {}

    private static final String COLUMNS = "id, project_id, status, prompts_created, scan_id, error, created_at, finished_at";

    private final JdbcClient db;

    public PromptPackRepository(JdbcClient db) {
        this.db = db;
    }

    /** A new running pack, or empty when one is already running for the project (REQ-25). */
    public Optional<Run> insertRunning(UUID projectId) {
        return db.sql("INSERT INTO prompt_pack_run (account_id, project_id) VALUES (:accountId, :projectId) "
                        + "ON CONFLICT (project_id) WHERE status = 'running' DO NOTHING RETURNING " + COLUMNS)
                .param("accountId", TenantContext.accountId()).param("projectId", projectId)
                .query(Run.class).optional();
    }

    public Optional<Run> latest(UUID projectId) {
        return db.sql("SELECT " + COLUMNS + " FROM prompt_pack_run WHERE account_id = :accountId AND project_id = :projectId "
                        + "ORDER BY created_at DESC LIMIT 1")
                .param("accountId", TenantContext.accountId()).param("projectId", projectId)
                .query(Run.class).optional();
    }

    public void finish(UUID id, String status, int promptsCreated, UUID scanId, String error) {
        db.sql("UPDATE prompt_pack_run SET status = :status, prompts_created = :created, scan_id = :scanId, "
                        + "error = :error, finished_at = now() WHERE id = :id AND account_id = :accountId")
                .param("status", status).param("created", promptsCreated).param("scanId", scanId).param("error", error)
                .param("id", id).param("accountId", TenantContext.accountId())
                .update();
    }

    /**
     * Boot recovery (REQ-27): core runs on one machine, so a pack still running at startup lost its thread.
     * System-wide on purpose: no tenant is bound at boot, and the row's own account is kept.
     */
    public int failInterrupted() {
        return db.sql("UPDATE prompt_pack_run SET status = 'failed', error = 'interrupted', finished_at = now() "
                + "WHERE status = 'running'").update();
    }
}
