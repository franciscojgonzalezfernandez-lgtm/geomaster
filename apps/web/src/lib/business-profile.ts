/** Business profile form state and core 422 mapping (onboarding-agent T11, REQ-18). */

export const PROFILE_FIELDS = ["brand", "category", "offering", "location"] as const;
export type ProfileField = (typeof PROFILE_FIELDS)[number];
export type ProfileValues = Record<ProfileField, string>;

/** Core rejects longer values; one line each. */
export const PROFILE_FIELD_MAX = 200;

/** `values` echoes the input back, because React resets the form after an action. */
export type ProfileFormState = { error?: ProfileField | "generic"; values?: ProfileValues; saved?: boolean };

export function profileValues(source: Partial<Record<ProfileField, unknown>> | null | undefined): ProfileValues {
  const text = (f: ProfileField) => String(source?.[f] ?? "").trim();
  return { brand: text("brand"), category: text("category"), offering: text("offering"), location: text("location") };
}

/** Core answers an invalid value with `field`. */
export function profileProblem(problem: unknown): ProfileField | "generic" {
  const p = (problem && typeof problem === "object" ? problem : {}) as Record<string, unknown>;
  const field = p.field ?? (p.properties as Record<string, unknown> | undefined)?.field;
  return PROFILE_FIELDS.find((f) => f === field) ?? "generic";
}
