-- V17: competitor suggestions are recorded as onboarding calls (spec: specs/onboarding-agent T6; REQ-19, REQ-8; ADR-0005).
-- Suggestions themselves are not stored: only what the user accepts becomes a brand.

ALTER TABLE onboarding_llm_call DROP CONSTRAINT onboarding_llm_call_purpose_check;
ALTER TABLE onboarding_llm_call ADD CONSTRAINT onboarding_llm_call_purpose_check
    CHECK (purpose IN ('prompt_suggestions', 'profile_inference', 'competitor_suggestions'));
