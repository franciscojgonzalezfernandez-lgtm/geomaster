# Web audit — Requirements

Traces to: FR-AUD-01, FR-AUD-02, FR-REC-02 (`technical`), NFR-05, NFR-13; geo-score REQ-5; recommendations REQ-1

## User stories

- As an SME owner, I want to know whether AI assistants can read my website at all, so that I fix the basics before working on content.
- As an in-house marketer, I want each technical problem as a recommendation with the evidence (the robots rule, the missing file), so that I can hand it to whoever runs the site.
- As the owner of GEOMASTER, I want the GEO Score to include its fifth axis, so that the score means what the PRD says.

## Acceptance criteria (EARS)

### Checks

- REQ-1: THE SYSTEM SHALL audit a project's own site with these checks, each with a fixed weight and a result `pass`, `partial`, `fail` or `not_applicable`, and the evidence that decided it:
  - `ai_bots` (25): the share of AI crawlers (`GPTBot`, `OAI-SearchBot`, `ChatGPT-User`, `Google-Extended`, `ClaudeBot`, `Claude-SearchBot`, `PerplexityBot`) that `robots.txt` lets fetch the home page; evidence: the blocked agents.
  - `llms_txt` (10): `/llms.txt` answers 2xx with a text type and is not empty.
  - `structured_data` (20): the home page has at least one valid JSON-LD block; full credit when it declares `Organization`, `LocalBusiness` (or a subtype) or `WebSite`.
  - `sitemap` (15): `robots.txt` lists a sitemap, or `/sitemap.xml` answers 2xx with an XML type.
  - `content_without_js` (20): the home page HTML, with scripts, styles and markup removed, has at least 150 words of visible text.
  - `hreflang` (10): WHEN the project measures more than one language, the home page links `hreflang` alternates for every measured language; otherwise `not_applicable`.
- REQ-2: THE SYSTEM SHALL compute the audit score (0–100) as the weighted mean of the applicable checks, where `pass` = 1, `partial` = its fraction and `fail` = 0, and SHALL store it with the check list and an audit version (`audit-1`).
- REQ-3: THE SYSTEM SHALL fetch only the project's domain and its subdomains through the guarded fetcher (public addresses, checked redirects, timeout, size cap), identify itself with its own user agent, and never execute JavaScript.
- REQ-4: IF the home page cannot be fetched, THEN THE SYSTEM SHALL store the audit as `failed` with the reason and SHALL NOT replace the last successful audit's score.

### When it runs

- REQ-5: WHILE an active project has no audit created in the last 6 days and none queued or running, THE SYSTEM SHALL queue one (checked every 5 minutes), so a new project is audited within minutes, before its first scan is analysed in the normal case; an audit never blocks a scan.
- REQ-6: WHEN the user asks to re-run the audit, THE SYSTEM SHALL queue one unless an audit of that project is queued or running, or one finished in the last 10 minutes.
- REQ-7: Audits SHALL be retry-safe: a queued audit is claimed with `SKIP LOCKED`, retried at most 3 times on fetch errors, and at most one is queued or running per project.

### Score and recommendations

- REQ-8: WHEN a GEO Score snapshot is computed and the project has a successful audit, THE SYSTEM SHALL use the latest one as T and the formula version `geo-1`; otherwise geo-score REQ-5 stays in force.
- REQ-9: WHEN recommendations are computed and the project has a successful audit, THE SYSTEM SHALL emit one `technical` candidate per failed or partial check of the latest one, keyed by the check id and filed under the window's main measurement language, with high confidence and the point range of what T gains when the check passes (its share of the applicable weights × what is missing). Its text stays the per-check template (no agent call). WHEN a technical recommendation marked done meets the first audit started after it, THE SYSTEM SHALL set it `verified` if the check now passes (or no longer applies) and `no_impact` otherwise.
- REQ-10: THE SYSTEM SHALL expose the latest audit (score, status, audited at, checks with evidence) through the core API and show it in the web app in EN, DE, FR and ES, with a re-run action.

### Cost

- REQ-11: An audit SHALL make no LLM call and at most 4 HTTP requests to the client's site.

## Out of scope

- Page-by-page audits beyond the home page, Core Web Vitals and Lighthouse runs.
- Rendering with a headless browser (a site that needs JavaScript fails `content_without_js`; that is the finding).
- Writing the fix (an artifact can generate the JSON-LD; `llms.txt` generation is a launch artifact).
