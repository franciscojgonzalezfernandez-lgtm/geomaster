-- V13: RAG index and artifacts (spec: specs/artifacts T1; REQ-1..REQ-19; ADR-0005, ADR-0008).
-- Every table is tenant-owned: account_id on each row, composite FKs keep rows inside one account.

-- One page to index per project and URL: the client's site (own) or a page the engines cite (cited).
-- Claimed by the index worker with SKIP LOCKED and a lease (ADR-0004).
CREATE TABLE index_page (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid        NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid        NOT NULL,
    url              text        NOT NULL CHECK (length(url) BETWEEN 8 AND 2048),
    kind             text        NOT NULL CHECK (kind IN ('own', 'cited')),
    locale           text        CHECK (locale IN ('en', 'de', 'fr', 'es')),   -- detected on fetch (REQ-4)
    status           text        NOT NULL DEFAULT 'pending'
                         CHECK (status IN ('pending', 'indexed', 'skipped', 'failed')),
    reason           text,                                  -- e.g. robots_disallowed, too_large, http_404
    content_hash     text,                                  -- unchanged hash = no re-embedding (REQ-5)
    source_scan_id   uuid,                                  -- scan whose citations queued a cited page (REQ-2)
    attempts         smallint    NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz NOT NULL DEFAULT now(),
    lease_until      timestamptz,
    fetched_at       timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (project_id, url),
    UNIQUE (id, account_id),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (source_scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE SET NULL (source_scan_id)
);
CREATE INDEX idx_index_page_pending ON index_page (next_attempt_at) WHERE status IN ('pending', 'failed');
CREATE INDEX idx_index_page_project_kind ON index_page (account_id, project_id, kind, fetched_at);

-- One section of an indexed page with its embedding and a full-text vector in the page's language (REQ-4).
-- The column width is pinned to the embedding model's dimensions (design: embedding model, T2).
CREATE TABLE rag_chunk (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid        NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid        NOT NULL,
    page_id          uuid        NOT NULL,
    locale           text        NOT NULL CHECK (locale IN ('en', 'de', 'fr', 'es')),
    ord              integer     NOT NULL CHECK (ord >= 0),
    heading          text,
    text             text        NOT NULL CHECK (length(text) BETWEEN 1 AND 20000),
    token_count      integer     NOT NULL DEFAULT 0 CHECK (token_count >= 0),
    tsv              tsvector    GENERATED ALWAYS AS (to_tsvector(
                         CASE locale
                             WHEN 'de' THEN 'german'::regconfig
                             WHEN 'fr' THEN 'french'::regconfig
                             WHEN 'es' THEN 'spanish'::regconfig
                             ELSE 'english'::regconfig
                         END,
                         coalesce(heading, '') || ' ' || text)) STORED,
    embedding        vector(1536) NOT NULL,
    embedding_model  text        NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (page_id, ord),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (page_id, account_id) REFERENCES index_page (id, account_id) ON DELETE CASCADE
);
CREATE INDEX idx_rag_chunk_embedding ON rag_chunk USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_rag_chunk_tsv ON rag_chunk USING gin (tsv);
CREATE INDEX idx_rag_chunk_scope ON rag_chunk (account_id, project_id, locale);

-- Cost record of every embedding call, for indexing and for retrieval queries (REQ-6, NFR-04).
CREATE TABLE rag_embedding_call (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id       uuid          NOT NULL,
    page_id          uuid,
    purpose          text          NOT NULL CHECK (purpose IN ('index', 'query')),
    model            text          NOT NULL,
    input_tokens     integer       NOT NULL DEFAULT 0 CHECK (input_tokens >= 0),
    cost_chf         numeric(12,6) NOT NULL DEFAULT 0 CHECK (cost_chf >= 0),
    price_version    text,
    latency_ms       integer       NOT NULL DEFAULT 0 CHECK (latency_ms >= 0),
    outcome          text          NOT NULL CHECK (outcome IN ('ok', 'error')),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (page_id, account_id) REFERENCES index_page (id, account_id) ON DELETE SET NULL (page_id)
);
CREATE INDEX idx_rag_embedding_call_account_created ON rag_embedding_call (account_id, created_at);

-- One generated artifact version per recommendation, type and language (REQ-9, REQ-14, REQ-15).
-- Regenerating adds a row with the next version. Only counted rows use the monthly limit (REQ-11, REQ-17).
CREATE TABLE artifact (
    id                 uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id         uuid          NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    project_id         uuid          NOT NULL,
    recommendation_id  uuid          NOT NULL,
    type               text          NOT NULL CHECK (type IN ('brief', 'faq', 'schema')),
    locale             text          NOT NULL CHECK (locale IN ('en', 'de', 'fr', 'es')),
    version            integer       NOT NULL DEFAULT 1 CHECK (version >= 1),
    status             text          NOT NULL DEFAULT 'generating'
                           CHECK (status IN ('generating', 'ready', 'failed')),
    reason             text,                                -- e.g. grounding_failed, invalid_output
    content            jsonb,                               -- as generated, per type schema
    edited_content     jsonb,                               -- the user's edit (REQ-15)
    sources            jsonb         NOT NULL DEFAULT '[]'::jsonb,   -- [{id, url, kind, excerpt}] (REQ-16)
    model              text,
    input_tokens       integer       NOT NULL DEFAULT 0 CHECK (input_tokens >= 0),
    output_tokens      integer       NOT NULL DEFAULT 0 CHECK (output_tokens >= 0),
    cost_chf           numeric(12,6) NOT NULL DEFAULT 0 CHECK (cost_chf >= 0),
    price_version      text,
    counted            boolean       NOT NULL DEFAULT false,
    attempts           smallint      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at    timestamptz   NOT NULL DEFAULT now(),
    lease_until        timestamptz,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    finished_at        timestamptz,
    UNIQUE (recommendation_id, type, locale, version),
    UNIQUE (id, account_id),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (recommendation_id, account_id) REFERENCES recommendation (id, account_id) ON DELETE CASCADE,
    CHECK ((status = 'ready') = (content IS NOT NULL)),
    CHECK (NOT counted OR status = 'ready')
);
-- At most one artifact generating per recommendation and type (REQ-19): a second request gets 409.
CREATE UNIQUE INDEX uq_artifact_generating ON artifact (recommendation_id, type) WHERE status = 'generating';
CREATE INDEX idx_artifact_pending ON artifact (next_attempt_at) WHERE status = 'generating';
CREATE INDEX idx_artifact_counted_month ON artifact (account_id, created_at) WHERE counted;
CREATE INDEX idx_artifact_recommendation ON artifact (account_id, recommendation_id, type, version DESC);
