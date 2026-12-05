# artifacts — Requirements

Traces to: FR-ART-01..FR-ART-04, FR-REC-01, FR-EXT-04 (index reused later), NFR-04, NFR-05, NFR-07, NFR-08, NFR-12, NFR-13; ADR-0008 (RAG), ADR-0007 (providers).

The **generate** step of the measure → recommend → generate → verify loop. From a recommendation the
user generates a ready-to-publish piece (a content brief, an FAQ block or JSON-LD schema) in the
measurement language the recommendation affects. Every artifact is grounded: it is built from the
recommendation's evidence, the client's own site and the pages the AI engines cite, retrieved from a
per-project index, never written from scratch.

Beta scope (B): brief, FAQ, JSON-LD schema. Launch scope (L): comparison, lead paragraph, `llms.txt`,
and the monthly limit shown in the pricing page. The index, retrieval and generator are built so the
launch types only add a schema and a prompt.

## Definitions

- **Index**: per project and measurement language, the cleaned, chunked and embedded text of the
  client's site (`own`) and of the pages the engines cite in the project's answers (`cited`).
- **Chunk**: one section of a page (heading + text, about 300–600 tokens), with an embedding and a
  language-aware full-text vector.
- **Sources**: the chunks and answer quotes an artifact was built from, each with its URL.
- **Artifact**: one generated piece of a given type and language, tied to one recommendation,
  editable by the user, with its sources and its generation cost.

## User stories

- As an in-house marketer, I want a content brief built from what the AI engines already cite so that my writer starts from evidence, not a blank page.
- As an SME owner, I want an FAQ block and its schema in German and French so that I can paste them into my site without an agency.
- As a consultant, I want to edit and regenerate an artifact and see which pages it drew on so that I can defend it to my client.

## Acceptance criteria (EARS)

### Index (FR-ART-02, ADR-0008)
- REQ-1: WHILE a project's plan allows artifacts (`artifactsPerMonth` > 0 or null), THE SYSTEM SHALL index the client's site at most weekly: the pages listed in its sitemap or linked from its home page, on its own domain and subdomains, up to `maxOwnPages` (config, default 40).
- REQ-2: WHEN a scan of such a project is analysed, THE SYSTEM SHALL index the most-cited third-party URLs of that scan, up to `maxCitedPages` (config, default 25), skipping pages indexed less than 7 days ago.
- REQ-3: THE SYSTEM SHALL fetch only http(s) public addresses, honour `robots.txt` for its user agent, follow at most 3 redirects, and cap time and size per page, reusing the onboarding `SiteReader` guards.
- REQ-4: THE SYSTEM SHALL split each page into chunks per section, detect each page's language (`<html lang>`, then content), store a full-text vector in that language's configuration and an embedding from the configured embedding model through the provider layer.
- REQ-5: IF a page's content hash is unchanged since its last indexing, THEN THE SYSTEM SHALL keep its chunks and make no embedding call.
- REQ-6: THE SYSTEM SHALL record every embedding call with provider, model, tokens and cost (NFR-04).

### Retrieval (ADR-0008)
- REQ-7: WHEN generating an artifact, THE SYSTEM SHALL retrieve chunks for the project and the artifact's language with hybrid search (vector and full-text, fused with Reciprocal Rank Fusion), filtered by `account_id` and `project_id`, returning at most `maxChunks` (default 8) with at least 2 `own` chunks when any exist.
- REQ-8: THE SYSTEM SHALL choose the embedding model with a retrieval eval (recall@8 over labelled queries in EN, DE, FR, ES) and record the result in `design.md` before the beta.

### Generation (FR-ART-01..FR-ART-03)
- REQ-9: WHEN a user asks for an artifact of a type allowed for the recommendation's type, THE SYSTEM SHALL generate it asynchronously with one structured call through `ProviderAdapter`, in the recommendation's measurement language, and return its id at once.
- REQ-10: THE SYSTEM SHALL pass the generator only the recommendation's facts and evidence quotes, the brand and domain, and the retrieved chunks with their ids, and SHALL require each claim-bearing item of the output to name the source ids it rests on.
- REQ-11: IF an output item names a source id it was not given, or the output does not match the type's schema, THEN THE SYSTEM SHALL retry once and otherwise mark the artifact `failed` with the reason, without counting it against the monthly limit.
- REQ-12: THE SYSTEM SHALL reject a JSON-LD artifact that does not parse, that uses a `@type` outside the allowed list, or whose facts (name, URL, address, prices, FAQ answers) are not present in an `own` chunk.
- REQ-13: THE SYSTEM SHALL not copy third-party text: an output containing 12 or more consecutive words from a `cited` chunk SHALL be retried once, then failed.
- REQ-14: THE SYSTEM SHALL store each artifact with its type, language, content, sources (URL, kind, chunk excerpt), model, tokens and cost.

### Editing (FR-ART-03)
- REQ-15: THE SYSTEM SHALL let the user edit an artifact's content, keep the generated version, copy either as text (brief, FAQ) or as a `<script type="application/ld+json">` block (schema), and regenerate it as a new version.
- REQ-16: THE SYSTEM SHALL show, for every artifact, the sources it was built from, own and third-party, as links.

### Limits and cost (FR-ART-04, NFR-04)
- REQ-17: THE SYSTEM SHALL count each successful generation (regenerations included) against the account's `artifactsPerMonth` from `packages/plans/plans.json`, per calendar month, and reject a request beyond it with 403 `limit=artifacts`.
- REQ-18: THE SYSTEM SHALL keep an artifact within CHF 0.10 on average (PRD), bounded input, and SHALL refuse new generations with 503 `reason=budget_paused` while the budget guard pauses generation.
- REQ-19: THE SYSTEM SHALL allow at most one artifact `generating` per recommendation and type, answering 409 to a second request.

### API and UI (NFR-05, NFR-07, NFR-08)
- REQ-20: THE SYSTEM SHALL scope every artifact and index read and write by `account_id` (404 otherwise).
- REQ-21: THE SYSTEM SHALL offer, on the recommendation detail, the artifact types allowed for its type, the remaining monthly count, and the artifacts already generated with their status.
- REQ-22: THE SYSTEM SHALL take every UI string from `packages/i18n` in EN, DE, FR and ES and meet WCAG 2.1 AA, with the generating state announced to assistive technology.

## Out of scope

- Comparison, lead paragraph and `llms.txt` types (launch; schemas added then).
- Gap analysis over the index (FR-EXT-04, launch); it reuses this index.
- Publishing to the client's CMS; the user copies the artifact.
- Indexing pages behind login or rendered only with JavaScript (the web audit reports the latter).
