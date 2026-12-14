import { NextIntlClientProvider } from "next-intl";
import { getMessages } from "next-intl/server";
import type { ReactNode } from "react";

import { CLIENT_NAMESPACES, type ClientScope } from "./client-namespaces";

/** Gives the client components below it the strings of `scope`. A nested provider replaces the outer one, so `shared` is always included. */
export async function ClientMessages({ scope, children }: { scope: ClientScope; children: ReactNode }) {
  const all = await getMessages();
  const names = new Set<keyof typeof all>([...CLIENT_NAMESPACES.shared, ...CLIENT_NAMESPACES[scope]]);
  const messages = Object.fromEntries([...names].map((n) => [n, all[n]]));
  return <NextIntlClientProvider messages={messages}>{children}</NextIntlClientProvider>;
}
