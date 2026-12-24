-- V20: notification outbox and preferences (spec: specs/notifications; ADR-0005, ADR-0014).
-- Core writes what must be told and to whom; web composes and sends it. No address or content is stored.

CREATE TABLE notification (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       uuid        NOT NULL REFERENCES account(id)  ON DELETE CASCADE,
    user_id          uuid        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    project_id       uuid,
    scan_id          uuid,
    kind             text        NOT NULL CHECK (kind IN ('scan_finished', 'scan_failed', 'weekly_summary')),
    dedupe_key       text        NOT NULL,              -- e.g. scan_finished:<scan id>
    status           text        NOT NULL DEFAULT 'pending'
                         CHECK (status IN ('pending', 'sending', 'sent', 'skipped', 'failed')),
    attempts         smallint    NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz NOT NULL DEFAULT now(),
    locked_until     timestamptz,                       -- lease; an expired lease is reclaimable
    last_error       text,
    created_at       timestamptz NOT NULL DEFAULT now(),
    finished_at      timestamptz,
    -- Once per recipient, whatever is retried, repaired or run twice (REQ-1, REQ-9).
    UNIQUE (user_id, dedupe_key),
    FOREIGN KEY (project_id, account_id) REFERENCES project (id, account_id) ON DELETE CASCADE,
    FOREIGN KEY (scan_id, account_id) REFERENCES scan (id, account_id) ON DELETE CASCADE,
    CHECK (kind = 'weekly_summary' OR (project_id IS NOT NULL AND scan_id IS NOT NULL))
);
CREATE INDEX idx_notification_open ON notification (next_attempt_at) WHERE status IN ('pending', 'sending');
CREATE INDEX idx_notification_project ON notification (project_id, kind, created_at);

-- Per user, not per account. No row means every kind is on (REQ-7).
CREATE TABLE notification_preference (
    user_id            uuid        PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    scan_emails        boolean     NOT NULL DEFAULT true,
    weekly_summary     boolean     NOT NULL DEFAULT true,
    unsubscribe_token  uuid        NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    updated_at         timestamptz NOT NULL DEFAULT now()
);
