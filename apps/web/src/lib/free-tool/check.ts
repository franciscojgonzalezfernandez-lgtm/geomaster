import "server-only";

import type { components } from "@geomaster/api-contract";
import { connection } from "next/server";
import { cache } from "react";

import { coreForFreeTool } from "@/lib/core";

import { freeToolPublished } from "./engines";
import { isCheckId } from "./result";

export type FreeCheck = components["schemas"]["FreeCheck"];

/** Asks core for a check, every time. */
export async function fetchCheck(id: string): Promise<FreeCheck | "missing" | "error"> {
  try {
    const core = await coreForFreeTool();
    const { data, response } = await core.GET("/v1/free-checks/{id}", { params: { path: { id } } });
    return data ?? (response.status === 404 ? "missing" : "error");
  } catch (e) {
    console.error(`[free-check] not loaded: ${e instanceof Error ? e.message : String(e)}`);
    return "error";
  }
}

/** A check by its id, once per request; "missing" for an unknown, malformed or deleted one (REQ-14). */
export const loadCheck = cache(async (id: string): Promise<FreeCheck | "missing" | "error"> => {
  if (!freeToolPublished() || !isCheckId(id)) return "missing";
  await connection(); // never prerendered: the call signs a token with the current time
  return fetchCheck(id);
});
