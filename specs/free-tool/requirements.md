# Free tool — Requirements

Traces to: FR-FREE-01..05, FR-OPS-02, FR-SCN-07, NFR-01, NFR-04, NFR-05, NFR-06, NFR-07, NFR-08, NFR-09

## User stories

- As a visitor, I want to see in 30 seconds whether ChatGPT, Gemini or Claude names my business, without signing up, so that I know if I have a problem.
- As a visitor, I want a link and an image of my result, so that I can show it to my colleagues.
- As the owner, I want every anonymous check to be limited and paused before it hurts the budget, so that the tool brings customers without risk.

## Acceptance criteria (EARS)

### Landings

- REQ-1: THE SYSTEM SHALL publish one landing per engine (ChatGPT, Gemini, Claude) in EN, DE, FR and ES: 12 pages with their own title, description, `hreflang` alternates, structured data and sitemap entry.
- REQ-2: THE SYSTEM SHALL ask only for a domain, a country (CH, DE, AT, ES; CH by default) and an email address; the language is the page's and the engine is the landing's.
- REQ-3: THE SYSTEM SHALL keep Lighthouse ≥ 90 on the landings: the Turnstile script loads only when the visitor starts using the form.

### Check

- REQ-4: WHEN a visitor submits a domain, THE SYSTEM SHALL verify the Turnstile token on the server before anything else; IF it is missing, invalid or cannot be verified, THEN THE SYSTEM SHALL start no check and say so.
- REQ-5: WHEN a check runs, THE SYSTEM SHALL read the home page, infer the brand and its category, write one real question of that category that names neither the brand nor its domain, ask it once to the landing's engine with web search, and extract the brands the answer names.
- REQ-6: THE SYSTEM SHALL show the question, the literal answer with the brands highlighted, whether the visitor's brand appears and in which position, the other brands named and the sources cited; Gemini answers SHALL carry their Google Search Suggestions (FR-SCN-07).
- REQ-7: THE SYSTEM SHALL say next to every result that one question is one sample, not a measurement, and lead to the free scan (FR-FREE-03).
- REQ-8: THE SYSTEM SHALL finish a check in under 30 s (p95) and show progress meanwhile; IF it takes more than 90 s or a step fails, THEN THE SYSTEM SHALL end it as failed with a message and a way to try again.

### Limits and cost

- REQ-9: WHEN the same domain, engine, language and country was checked in the last 24 hours without failing, THE SYSTEM SHALL return that check instead of a new one, at no cost and without counting it against any limit.
- REQ-10: THE SYSTEM SHALL refuse a new check once, in the last 24 hours, the same client has started 5, the same domain 6 or all visitors together 40 (defaults, from configuration), and say which limit it was and that it resets within a day.
- REQ-11: WHILE the budget guard pauses the free tool (`free_tool_paused`), THE SYSTEM SHALL refuse new checks, keep serving existing results and offer the sign-up instead.
- REQ-12: THE SYSTEM SHALL record the real cost of every provider call of a check, and that cost SHALL count in the budget guard's spend and in the costs backoffice.
- REQ-13: WHERE the free tool is not enabled or its keys are missing, THE SYSTEM SHALL not publish or link the landings.

### Sharing and privacy

- REQ-14: THE SYSTEM SHALL give every result its own unguessable URL with an Open Graph image; result pages are `noindex`.
- REQ-15: WHEN a check is done, THE SYSTEM SHALL send the result once to the visitor's email address.
- REQ-17: IF the visitor gives no valid email address, THEN THE SYSTEM SHALL start no check. The address need not be confirmed. WHEN a check starts, THE SYSTEM SHALL email the operators (`OPS_EMAILS`) the address, the domain, the engine and a link to the result, and say next to the field what the address is used for. The address SHALL reach neither core nor the database.
- REQ-16: THE SYSTEM SHALL never store an IP address: only a keyed hash of it (IPv6 by /64), removed after 48 hours. Checks are deleted after 90 days.

## Out of scope

- Several questions, engines or languages in one check: that is the free scan.
- A confidence interval on one answer (REQ-7 explains why).
