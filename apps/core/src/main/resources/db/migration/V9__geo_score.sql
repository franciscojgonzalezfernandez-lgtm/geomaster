-- V9: GEO Score snapshots (spec: specs/geo-score T2; REQ-1, REQ-4, REQ-7, REQ-8; ADR-0005).
-- One snapshot per window end scan x formula version: the unfiltered score, its five axes with
-- their 95 % intervals and denominators, per-engine counts and per-brand share of voice. Values are
-- percentages; NULL value/low/high means a zero denominator (n = 0). Filtered views are computed on
-- read and never stored (decision 3). Tenant-owned: account_id everywhere, composite foreign keys.

CREATE TABLE score_snapshot (
    id                    uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id            uuid         NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id            uuid         NOT NULL,
    scan_id               uuid         NOT NULL,           -- last scan of the window
    formula_version       text         NOT NULL CHECK (formula_version ~ '^geo-[0-9]+(-noT)?$'),
    window_scan_ids       uuid[]       NOT NULL CHECK (cardinality(window_scan_ids) BETWEEN 1 AND 4),
    answers               integer      NOT NULL CHECK (answers >= 0),
    answers_without_data  integer      NOT NULL CHECK (answers_without_data >= 0),
    score                 numeric(5,2),
    score_low             numeric(5,2),
    score_high            numeric(5,2),
    score_n               integer      NOT NULL CHECK (score_n >= 0),
    p                     numeric(5,2),
    p_low                 numeric(5,2),
    p_high                numeric(5,2),
    p_n                   integer      NOT NULL CHECK (p_n >= 0),
    r                     numeric(5,2),
    r_low                 numeric(5,2),
    r_high                numeric(5,2),
    r_n                   integer      NOT NULL CHECK (r_n >= 0),
    v                     numeric(5,2),
    v_low                 numeric(5,2),
    v_high                numeric(5,2),
    v_n                   integer      NOT NULL CHECK (v_n >= 0),
    a                     numeric(5,2),
    a_low                 numeric(5,2),
    a_high                numeric(5,2),
    a_n                   integer      NOT NULL CHECK (a_n >= 0),
    t                     numeric(5,2),                     -- NULL while pending (no web-audit yet)
    untracked_mentions    integer      NOT NULL CHECK (untracked_mentions >= 0),
    versions              jsonb        NOT NULL,            -- formula, extractor, resolver, models
    seed                  bigint       NOT NULL,
    computed_at           timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (scan_id, formula_version),
    UNIQUE (id, account_id),
    FOREIGN KEY (scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    CHECK ((score IS NULL) = (score_n = 0)),
    CHECK ((t IS NULL) = (formula_version LIKE '%-noT'))
);
CREATE INDEX idx_score_snapshot_project ON score_snapshot (project_id, computed_at);
-- Invalidation after re-resolution: snapshots whose window holds a given scan (REQ-9).
CREATE INDEX idx_score_snapshot_window ON score_snapshot USING gin (window_scan_ids);

CREATE TABLE score_snapshot_engine (
    snapshot_id  uuid         NOT NULL,
    account_id   uuid         NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    engine       text         NOT NULL CHECK (engine IN ('openai', 'gemini', 'claude')),
    model        text,
    answers      integer      NOT NULL CHECK (answers >= 0),
    hits         integer      NOT NULL CHECK (hits >= 0 AND hits <= answers),
    presence     numeric(5,2),
    low          numeric(5,2),
    high         numeric(5,2),
    PRIMARY KEY (snapshot_id, engine),
    FOREIGN KEY (snapshot_id, account_id) REFERENCES score_snapshot (id, account_id) ON DELETE CASCADE
);

CREATE TABLE score_snapshot_brand (
    snapshot_id  uuid         NOT NULL,
    account_id   uuid         NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    brand_id     uuid         NOT NULL,
    mentions     integer      NOT NULL CHECK (mentions >= 0),
    share        numeric(5,2),
    low          numeric(5,2),
    high         numeric(5,2),
    PRIMARY KEY (snapshot_id, brand_id),
    FOREIGN KEY (snapshot_id, account_id) REFERENCES score_snapshot (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (brand_id, account_id) REFERENCES brand (id, account_id)
);
