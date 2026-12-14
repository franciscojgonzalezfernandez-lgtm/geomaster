-- Why a unit failed, when the cause needs its own handling (scan-engine REQ-22). 'provider_credit':
-- our account with the engine's provider had no credit left. Such a unit is not retried on the usual
-- schedule (every retry would fail the same way and use the scan's repairs up); it is retried once
-- the engine has answered again.
ALTER TABLE scan_unit
    ADD COLUMN fail_kind text CHECK (fail_kind IN ('provider_credit'));

UPDATE scan_unit
SET fail_kind = 'provider_credit'
WHERE status = 'failed'
  AND (last_error LIKE '%insufficient_quota%' OR last_error LIKE 'HTTP 402: gemini%');
