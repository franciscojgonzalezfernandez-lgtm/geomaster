-- V16: the business profile of a project (spec: specs/onboarding-agent T5; REQ-18; FR-ONB-01; ADR-0005).
-- Inferred from the home page, then confirmed or corrected by the user. At most one row per project;
-- confirmed_at IS NULL = inferred only, and not yet used for suggestions.

CREATE TABLE project_profile (
    project_id    uuid        PRIMARY KEY,
    account_id    uuid        NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    brand         text        NOT NULL CHECK (char_length(brand) <= 200),
    category      text        NOT NULL CHECK (char_length(category) <= 200),
    offering      text        NOT NULL CHECK (char_length(offering) <= 200),
    location      text        NOT NULL CHECK (char_length(location) <= 200),
    site_read     boolean     NOT NULL DEFAULT false,
    confirmed_at  timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE
);
CREATE INDEX idx_project_profile_account ON project_profile (account_id);

ALTER TABLE onboarding_llm_call DROP CONSTRAINT onboarding_llm_call_purpose_check;
ALTER TABLE onboarding_llm_call ADD CONSTRAINT onboarding_llm_call_purpose_check
    CHECK (purpose IN ('prompt_suggestions', 'profile_inference'));
