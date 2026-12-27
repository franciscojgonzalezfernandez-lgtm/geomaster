-- V23: key runs, the second weekly measurement of the key prompts (spec: specs/scan-engine T19; REQ-25, REQ-26).
-- 'key' scans never enter the score window, the recommendations or the emails.
ALTER TABLE scan ADD COLUMN scope text NOT NULL DEFAULT 'full' CHECK (scope IN ('full', 'key'));
