import type { components } from "@geomaster/api-contract";

/** Pure helpers behind the artifact screens (artifacts REQ-15, REQ-16, REQ-21). */

export type ArtifactSummary = components["schemas"]["ArtifactSummary"];
export type ArtifactDetail = components["schemas"]["ArtifactDetail"];
export type ArtifactList = components["schemas"]["ArtifactList"];
export type ArtifactSource = components["schemas"]["ArtifactSource"];
export type ArtifactType = "brief" | "faq" | "schema";
export const ARTIFACT_TYPES: ArtifactType[] = ["brief", "faq", "schema"];

type Claim = { text?: string; sources?: string[] };
export type Brief = {
  title?: string;
  audience?: string;
  searchIntent?: string;
  keyMessages?: Claim[];
  outline?: { heading?: string; points?: Claim[] }[];
  facts?: Claim[];
  sourcesToEarn?: { url?: string; why?: string }[];
};
export type Faq = { items?: { question?: string; answer?: string; sources?: string[] }[] };
export type Schema = { jsonld?: string; sources?: string[] };

/** Artifacts are offered only where core generates them; off until the owner switches them on. */
export function artifactsEnabled(env: Record<string, string | undefined> = process.env): boolean {
  return env.ARTIFACTS_ENABLED === "true";
}

export function isArtifactType(v: string | undefined): v is ArtifactType {
  return v !== undefined && (ARTIFACT_TYPES as string[]).includes(v);
}

/** The version to show: the user's edit when there is one, else the generated content. */
export function shown(d: ArtifactDetail): Record<string, unknown> | undefined {
  return d.editedContent ?? d.content;
}

/** The JSON-LD text, pretty-printed when it parses. */
export function prettyJsonLd(jsonld: string | undefined): string {
  if (!jsonld) return "";
  try {
    return JSON.stringify(JSON.parse(jsonld), null, 2);
  } catch {
    return jsonld;
  }
}

/** What Copy puts on the clipboard (REQ-15): plain text for a brief or FAQ, a script block for a schema. */
export function copyText(type: ArtifactType, content: Record<string, unknown> | undefined, labels: Record<"audience" | "intent" | "messages" | "facts" | "earn", string>): string {
  if (!content) return "";
  if (type === "schema") {
    return `<script type="application/ld+json">\n${prettyJsonLd((content as Schema).jsonld)}\n</script>`;
  }
  if (type === "faq") {
    return ((content as Faq).items ?? []).map((i) => `${i.question ?? ""}\n${i.answer ?? ""}`).join("\n\n");
  }
  const b = content as Brief;
  const list = (xs: Claim[] | undefined) => (xs ?? []).map((x) => `- ${x.text ?? ""}`).join("\n");
  const parts = [
    `# ${b.title ?? ""}`,
    `${labels.audience}: ${b.audience ?? ""}`,
    `${labels.intent}: ${b.searchIntent ?? ""}`,
    `## ${labels.messages}\n${list(b.keyMessages)}`,
    ...(b.outline ?? []).map((s) => `## ${s.heading ?? ""}\n${list(s.points)}`),
  ];
  if ((b.facts ?? []).length > 0) parts.push(`## ${labels.facts}\n${list(b.facts)}`);
  if ((b.sourcesToEarn ?? []).length > 0) {
    parts.push(`## ${labels.earn}\n${(b.sourcesToEarn ?? []).map((s) => `- ${s.url ?? ""}: ${s.why ?? ""}`).join("\n")}`);
  }
  return parts.join("\n\n");
}

/** The newest version of each type, in the order the types are offered. */
export function latestByType(items: ArtifactSummary[]): ArtifactSummary[] {
  const best = new Map<string, ArtifactSummary>();
  for (const a of items) {
    const cur = best.get(a.type ?? "");
    if (!cur || (a.version ?? 0) > (cur.version ?? 0)) best.set(a.type ?? "", a);
  }
  return ARTIFACT_TYPES.flatMap((t) => (best.has(t) ? [best.get(t)!] : []));
}

export type ArtifactProblem = "limit" | "generating" | "notAllowed" | "paused" | "notReady" | "invalidJson" | "generic";

/** A refused request as a message key (core's stable codes, artifacts design API). */
export function artifactProblem(status: number | undefined, body?: { reason?: string; limit?: string }): ArtifactProblem {
  if (status === 403 && body?.limit === "artifacts") return "limit";
  if (status === 409) return body?.reason === "not_ready" ? "notReady" : "generating";
  if (status === 422 && body?.reason === "type_not_allowed") return "notAllowed";
  if (status === 503) return "paused";
  return "generic";
}

/** Failure reasons with their own message; anything else reads as a generic failure. */
export function failureKey(reason: string | undefined): "ungrounded" | "invalid_output" | "refusal" | "provider" {
  if (reason === "ungrounded" || reason === "invalid_output" || reason === "refusal") return reason;
  return "provider";
}

/** Parses the editor's JSON; null when it is not a JSON object. */
export function parseEdit(text: string): Record<string, unknown> | null {
  try {
    const v: unknown = JSON.parse(text);
    return v !== null && typeof v === "object" && !Array.isArray(v) ? (v as Record<string, unknown>) : null;
  } catch {
    return null;
  }
}

/** Sources grouped for display: the client's site first, then cited pages, then AI answers (REQ-16). */
export function groupSources(sources: ArtifactSource[]): ArtifactSource[] {
  const order = { own: 0, cited: 1, answer: 2 } as const;
  return [...sources].sort((a, b) => order[a.kind ?? "answer"] - order[b.kind ?? "answer"]);
}
