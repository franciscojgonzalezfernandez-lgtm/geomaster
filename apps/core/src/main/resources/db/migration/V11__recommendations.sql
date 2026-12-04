-- recommendations (specs/recommendations T1): generation runs, recommendations and their model calls.
-- Every table is tenant-owned: account_id on each row, composite FKs keep rows inside one account.

-- One generation run per analysed scan (REQ-24): the unique scan_id makes generation idempotent.
CREATE TABLE recommendation_run (
    id           uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id   uuid        NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id   uuid        NOT NULL,
    scan_id      uuid        NOT NULL UNIQUE,
    status       text        NOT NULL DEFAULT 'pending'
                     CHECK (status IN ('pending', 'running', 'done', 'failed', 'skipped')),
    reason       text,                                  -- e.g. insufficient_data, agent_failed
    candidates   integer     NOT NULL DEFAULT 0 CHECK (candidates >= 0),
    written      integer     NOT NULL DEFAULT 0 CHECK (written >= 0),
    attempts     smallint    NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now(),
    finished_at  timestamptz,
    UNIQUE (id, account_id),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE CASCADE
);
CREATE INDEX idx_recommendation_run_pending ON recommendation_run (next_attempt_at)
    WHERE status IN ('pending', 'failed');

-- A recommendation per project and key (type + target); later scans update it (REQ-12).
CREATE TABLE recommendation (
    id                  uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id          uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id          uuid          NOT NULL,
    key                 text          NOT NULL CHECK (length(key) BETWEEN 1 AND 300),
    type                text          NOT NULL CHECK (type IN (
                            'enter_cited_sources', 'close_competitor_gap', 'create_faq', 'comparison_content',
                            'amplify_positive', 'increase_prominence', 'increase_visibility', 'quote_block',
                            'track_emerging_competitor', 'technical')),
    target              jsonb         NOT NULL,
    measurement_locale  text          NOT NULL CHECK (measurement_locale IN ('en', 'de', 'fr', 'es')),
    status              text          NOT NULL DEFAULT 'open' CHECK (status IN (
                            'open', 'in_progress', 'done', 'verified', 'no_impact', 'dismissed')),
    priority            numeric(6,2)  NOT NULL CHECK (priority >= 0),
    priority_label      text          NOT NULL CHECK (priority_label IN ('p1', 'p2', 'p3')),
    impact              text          NOT NULL CHECK (impact IN ('low', 'medium', 'high')),
    effort              text          NOT NULL CHECK (effort IN ('low', 'medium', 'high')),
    confidence          text          NOT NULL CHECK (confidence IN ('low', 'medium', 'high')),
    points_low          numeric(4,1)  NOT NULL CHECK (points_low >= 0),
    points_high         numeric(4,1)  NOT NULL CHECK (points_high >= points_low),
    affected            jsonb         NOT NULL,         -- prompts × engines × locales with answer counts
    evidence            jsonb         NOT NULL DEFAULT '[]'::jsonb,
    text                jsonb         NOT NULL,         -- {source, locales: {xx: {title, whyItMatters, startHere, assumptions}}}
    scans_open          integer       NOT NULL DEFAULT 1 CHECK (scans_open >= 1),
    first_scan_id       uuid          NOT NULL,
    last_scan_id        uuid          NOT NULL,
    baseline            jsonb,                          -- set on done (REQ-13)
    verification        jsonb,                          -- set when decided (REQ-14)
    status_changed_at   timestamptz   NOT NULL DEFAULT now(),
    done_at             timestamptz,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    UNIQUE (project_id, key),
    UNIQUE (id, account_id),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (first_scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (last_scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE CASCADE,
    CHECK ((status IN ('done', 'verified', 'no_impact')) = (done_at IS NOT NULL))
);
CREATE INDEX idx_recommendation_project_status ON recommendation (project_id, status, priority DESC);

-- Cost record of every agent and translation call (REQ-10, NFR-04).
CREATE TABLE recommendation_llm_call (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid          NOT NULL,
    run_id           uuid,
    purpose          text          NOT NULL CHECK (purpose IN ('write', 'translate')),
    locale           text          NOT NULL CHECK (locale IN ('en', 'de', 'fr', 'es')),
    requested_model  text          NOT NULL,
    model            text,
    input_tokens     integer       NOT NULL DEFAULT 0 CHECK (input_tokens >= 0),
    output_tokens    integer       NOT NULL DEFAULT 0 CHECK (output_tokens >= 0),
    cost_chf         numeric(12,6) NOT NULL DEFAULT 0 CHECK (cost_chf >= 0),
    price_version    text,
    latency_ms       integer       NOT NULL DEFAULT 0 CHECK (latency_ms >= 0),
    outcome          text          NOT NULL CHECK (outcome IN ('ok', 'refusal', 'max_tokens', 'invalid', 'error')),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (run_id, account_id) REFERENCES recommendation_run (id, account_id) ON DELETE SET NULL (run_id)
);
CREATE INDEX idx_recommendation_llm_call_account_created ON recommendation_llm_call (account_id, created_at);
