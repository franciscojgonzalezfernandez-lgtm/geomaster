import "server-only";

import { createHmac } from "node:crypto";
import { isIPv4, isIPv6 } from "node:net";

/** The part of an address one visitor keeps: a whole IPv4, or the /64 of an IPv6 (they can use all of it). */
export function clientNetwork(ip: string): string | null {
  if (isIPv4(ip)) return ip;
  if (!isIPv6(ip) || ip.includes("%")) return null;
  const mapped = /^::ffff:(\d+\.\d+\.\d+\.\d+)$/i.exec(ip)?.[1];
  if (mapped) return mapped;
  // The URL parser writes every IPv6 in one canonical form; then "::" is opened up.
  const [head = "", tail = ""] = new URL(`http://[${ip}]/`).hostname.slice(1, -1).split("::");
  const left = head.split(":").filter(Boolean);
  const right = tail.split(":").filter(Boolean);
  const groups = [...left, ...Array<string>(8 - left.length - right.length).fill("0"), ...right];
  return `${groups.slice(0, 4).join(":")}::/64`;
}

/** The visitor's address as Vercel reports it; it overwrites both headers, so a client cannot forge them. */
export const visitorIp = (headers: Headers): string =>
  (headers.get("x-real-ip") ?? headers.get("x-forwarded-for")?.split(",")[0] ?? "").trim();

/** Keyed hash core counts checks by (REQ-16): the address never leaves this function. */
export function clientKey(ip: string, secret: string | undefined = process.env.BETTER_AUTH_SECRET): string {
  if (!secret) throw new Error("BETTER_AUTH_SECRET is not set");
  // Visitors without a readable address share one key, so they share one limit.
  return createHmac("sha256", secret).update(`free-check:${clientNetwork(ip) ?? "unknown"}`).digest("hex");
}
