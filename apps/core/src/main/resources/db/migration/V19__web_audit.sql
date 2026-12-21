-- Web audit (specs/web-audit T2, REQ-1..REQ-7): one row per audit run of a project's own site.
-- Tenant-owned: account_id + composite FK to project. The row is also the work queue (ADR-0004).
CREATE TABLE web_audit (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid          NOT NULL,
    trigger          text          NOT NULL CHECK (trigger IN ('schedule', 'manual')),
    status           text          NOT NULL DEFAULT 'queued'
                         CHECK (status IN ('queued', 'running', 'done', 'failed')),
    reason           text,                       -- failed: e.g. home_http_404, home_io_error
    attempts         smallint      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz   NOT NULL DEFAULT now(),
    locked_until     timestamptz,                -- lease; an expired lease is reclaimable
    version          text,                       -- audit-1
    score            numeric(5,2)  CHECK (score >= 0 AND score <= 100),
    checks           jsonb,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    finished_at      timestamptz,
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    CHECK (status <> 'done' OR (score IS NOT NULL AND checks IS NOT NULL AND version IS NOT NULL AND finished_at IS NOT NULL)),
    CHECK (status <> 'failed' OR (reason IS NOT NULL AND finished_at IS NOT NULL))
);
-- At most one queued/running audit per project (REQ-7).
CREATE UNIQUE INDEX uq_web_audit_one_active_per_project ON web_audit (project_id)
    WHERE status IN ('queued', 'running');
CREATE INDEX idx_web_audit_latest_done ON web_audit (account_id, project_id, finished_at DESC) WHERE status = 'done';
CREATE INDEX idx_web_audit_claim ON web_audit (next_attempt_at) WHERE status = 'queued';
