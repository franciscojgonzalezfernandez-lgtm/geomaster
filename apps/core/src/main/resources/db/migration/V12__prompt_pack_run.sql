-- V12: background "prompt pack" runs (spec: specs/onboarding-agent T9; REQ-24..REQ-27; ADR-0005).
-- One row per click on "Suggest prompts": suggest a set, store it, start a scan. The row outlives the
-- page so the user can leave and come back. Tenant-owned: account_id + composite FK to project.

CREATE TABLE prompt_pack_run (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid        NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid        NOT NULL,
    status           text        NOT NULL DEFAULT 'running' CHECK (status IN ('running', 'done', 'failed')),
    prompts_created  integer     NOT NULL DEFAULT 0 CHECK (prompts_created >= 0),
    scan_id          uuid        REFERENCES scan(id) ON DELETE SET NULL,
    error            text,
    created_at       timestamptz NOT NULL DEFAULT now(),
    finished_at      timestamptz,
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE
);
-- At most one running pack per project (REQ-25): a second click joins the running one.
CREATE UNIQUE INDEX uq_prompt_pack_run_active ON prompt_pack_run (project_id) WHERE status = 'running';
CREATE INDEX idx_prompt_pack_run_project_created ON prompt_pack_run (account_id, project_id, created_at DESC);
