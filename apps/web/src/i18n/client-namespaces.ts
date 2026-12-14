import type { Messages } from "./messages";

type Namespace = keyof Messages;

/**
 * Strings sent to the browser, per part of the app. Server components translate on the server, so only
 * the namespaces used by client components are listed; without a list next-intl sends every string with
 * every page. `test/unit/client-namespaces.test.ts` fails when a client component needs a missing one.
 */
export const CLIENT_NAMESPACES = {
  /** Every page: language, theme and sign-out controls. */
  shared: ["Nav", "Theme"],
  signin: ["SignIn"],
  settings: ["AccountSettings"],
  projects: ["Brands", "BusinessProfile", "Filters", "Languages", "NewProject", "Project", "Recommendations"],
} as const satisfies Record<string, readonly Namespace[]>;

export type ClientScope = keyof typeof CLIENT_NAMESPACES;
