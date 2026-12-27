-- V21: anonymous checks of the free tool (spec: specs/free-tool; ADR-0005, ADR-0015).
-- Belongs to no account. No IP address or email is stored.

CREATE TABLE free_check (
    id            uuid          PRIMARY KEY DEFAULT gen_random_uuid(),   -- also the shareable URL
    domain        text          NOT NULL,
    engine        text          NOT NULL CHECK (engine IN ('openai', 'gemini', 'claude')),
    locale        text          NOT NULL CHECK (locale IN ('en', 'de', 'fr', 'es')),
    country       char(2)       NOT NULL,
    status        text          NOT NULL DEFAULT 'queued' CHECK (status IN ('queued', 'running', 'done', 'failed')),
    fail_reason   text,
    brand         text,
    category      text,
    question      text,
    llm_call_id   uuid          REFERENCES llm_call(id),
    result        jsonb,                                  -- brands named, with position
    cost_chf      numeric(12,6) NOT NULL DEFAULT 0 CHECK (cost_chf >= 0),  -- question + extraction; the answer is in llm_call
    client_key    text,                                   -- keyed hash of the IP, removed after 48 h (REQ-16)
    created_at    timestamptz   NOT NULL DEFAULT now(),
    finished_at   timestamptz
);
CREATE INDEX idx_free_check_created ON free_check (created_at);
CREATE INDEX idx_free_check_domain ON free_check (domain, created_at);
CREATE INDEX idx_free_check_client ON free_check (client_key, created_at) WHERE client_key IS NOT NULL;
