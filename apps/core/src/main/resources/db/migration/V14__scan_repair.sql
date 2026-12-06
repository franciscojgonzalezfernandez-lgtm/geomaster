-- Scan repair (scan-engine REQ-21): a finished scan whose answers or extractions failed (provider
-- out of credits, outage) is reopened later so its report completes. Bounded and spaced out.
ALTER TABLE scan
    ADD COLUMN repair_attempts  smallint     NOT NULL DEFAULT 0 CHECK (repair_attempts >= 0),
    ADD COLUMN last_repair_at   timestamptz;
