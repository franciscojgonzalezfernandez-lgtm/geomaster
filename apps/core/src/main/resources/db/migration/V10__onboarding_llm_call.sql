-- V10: cost record of onboarding-agent LLM calls (spec: specs/onboarding-agent T1; REQ-8; ADR-0005).
-- One row per provider call made to suggest prompts. Tenant-owned: account_id + composite FK to project.
-- Stores no prompt or answer text, only what the backoffice needs (FR-OPS-01, NFR-04).

CREATE TABLE onboarding_llm_call (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid          NOT NULL,
    purpose          text          NOT NULL CHECK (purpose IN ('prompt_suggestions')),
    locale           text          NOT NULL CHECK (locale IN ('en', 'de', 'fr', 'es')),
    requested_model  text          NOT NULL,
    model            text,
    input_tokens     integer       NOT NULL DEFAULT 0 CHECK (input_tokens >= 0),
    output_tokens    integer       NOT NULL DEFAULT 0 CHECK (output_tokens >= 0),
    cost_chf         numeric(12,6) NOT NULL DEFAULT 0 CHECK (cost_chf >= 0),
    price_version    text          NOT NULL,
    latency_ms       integer       NOT NULL DEFAULT 0 CHECK (latency_ms >= 0),
    outcome          text          NOT NULL CHECK (outcome IN ('ok', 'refusal', 'max_tokens', 'invalid', 'error')),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE
);
CREATE INDEX idx_onboarding_llm_call_account_created ON onboarding_llm_call (account_id, created_at);
