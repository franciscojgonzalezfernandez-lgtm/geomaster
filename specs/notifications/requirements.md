# Notifications — Requirements

Traces to: FR-NOT-01, FR-NOT-02, FR-DSH-06, NFR-05, NFR-06, NFR-08 · Constrained by: ADR-0004, ADR-0005, ADR-0014

Scans run every week without anyone watching. A customer only learns that there is something new by
opening the dashboard, so the value they pay for is easy to miss.

## User stories

- As a marketing manager, I want an email when a scan finishes, so that I look at the result while it is fresh.
- As a customer with several domains, I want one weekly summary, so that I do not have to open each project.
- As a customer, I want to be told when a scan could not be completed, so that a gap in my trend is no surprise.
- As a recipient, I want to choose what I get and stop it with one click.

## Acceptance criteria (EARS)

### What is sent

- REQ-1: WHEN a scan has been analysed, its GEO Score stored and its recommendations generated (or 30 minutes have passed since the analysis), THE SYSTEM SHALL email every member of the account once for that scan, and never again if the scan is later repaired or re-analysed.
- REQ-2: The scan email SHALL show the domain, the GEO Score with its 95 % interval, the change against the previous scan, how many recommendations are new, and a link to the project. IF there is too little data for a score, THEN it SHALL say so instead of showing a number.
- REQ-3: WHILE the account is on a plan without history, or the formula version changed between both scans, THE SYSTEM SHALL leave the change out (FR-DSH-06, methodology).
- REQ-4: IF a project's scans have produced no answer for 3 hours, THEN THE SYSTEM SHALL email the members one notice, at most one per project in 7 days, however many scans were retried.
- REQ-5: WHERE an account has two or more active projects, THE SYSTEM SHALL send one summary a week with every project's score and change.

### Choice and language

- REQ-6: THE SYSTEM SHALL write each email in the recipient's interface language (EN, DE, FR, ES), with numbers and dates in that locale, in HTML and plain text.
- REQ-7: THE SYSTEM SHALL let each user turn scan emails (REQ-1, REQ-4) and the weekly summary (REQ-5) on or off in the account settings; both start on.
- REQ-8: Every notification SHALL carry a link and `List-Unsubscribe` headers that turn that kind off with one click, without signing in.

### Delivery

- REQ-9: THE SYSTEM SHALL send each notification at most once per recipient, also across retries, restarts and concurrent instances.
- REQ-10: IF delivery fails, THEN THE SYSTEM SHALL retry with backoff up to 5 attempts and then record the failure; it SHALL drop a notification that is still unsent after 24 hours, and never notify about a scan that finished more than 24 hours ago.
- REQ-11: A failure to notify SHALL never delay or change a scan, its analysis or its score.
- REQ-12: The request that asks web to send SHALL carry only the notification's id: no personal data, and nothing that lets a caller choose the recipient or the content.
- REQ-13: WHERE notifications are not enabled, THE SYSTEM SHALL neither create nor send any.

## Out of scope

- Slack, in-app and webhook notifications (backlog).
- Alerts on score thresholds.
- Marketing email.
