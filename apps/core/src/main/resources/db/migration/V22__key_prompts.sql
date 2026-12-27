-- V22: key prompts, measured a second time each week (spec: specs/scan-engine T18; REQ-24, FR-SCN-02).
ALTER TABLE prompt ADD COLUMN is_key boolean NOT NULL DEFAULT false;
