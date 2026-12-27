import { afterEach, describe, expect, it, vi } from "vitest";

import { sitemapEntries } from "@/lib/blog/feeds";
import { clientKey, clientNetwork, visitorIp } from "@/lib/free-tool/client-key";
import { freeToolPublished } from "@/lib/free-tool/engines";
import { isEmail, refusal } from "@/lib/free-tool/errors";
import { verifyTurnstile } from "@/lib/free-tool/turnstile";

const TEST_SECRET = "1x0000000000000000000000000000000AA";

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("client key (free-tool REQ-16)", () => {
  it("counts an IPv6 visitor by their /64 and an IPv4 visitor by the whole address", () => {
    expect(clientNetwork("2001:db8:1:2:aaaa::1")).toBe(clientNetwork("2001:0db8:0001:0002:ffff:1:2:3"));
    expect(clientNetwork("2001:db8:1:2::1")).not.toBe(clientNetwork("2001:db8:1:3::1"));
    expect(clientNetwork("2001:db8::1")).toBe("2001:db8:0:0::/64");
    expect(clientNetwork("::1")).toBe("0:0:0:0::/64");
    expect(clientNetwork("::ffff:203.0.113.7")).toBe("203.0.113.7");
    expect(clientNetwork("not an ip")).toBeNull();
  });

  it("is a keyed hash core accepts", () => {
    const key = clientKey("203.0.113.7", "secret");
    expect(key).toMatch(/^[0-9a-f]{64}$/);
    expect(key).not.toBe(clientKey("203.0.113.7", "other"));
    expect(() => clientKey("203.0.113.7", "")).toThrow();
  });

  it("reads the address Vercel reports", () => {
    expect(visitorIp(new Headers({ "x-real-ip": "203.0.113.7", "x-forwarded-for": "198.51.100.1" }))).toBe("203.0.113.7");
    expect(visitorIp(new Headers({ "x-forwarded-for": "198.51.100.1, 10.0.0.1" }))).toBe("198.51.100.1");
  });
});

describe("Turnstile (free-tool REQ-4)", () => {
  const answer = (body: object, status = 200) => vi.stubGlobal("fetch", vi.fn(async () => Response.json(body, { status })));
  const good = { success: true, action: "free_check", hostname: "geo-masterizer.com" };

  it("accepts a token made for this form on this site, and no other", async () => {
    vi.stubEnv("SITE_URL", "https://geo-masterizer.com");
    vi.spyOn(console, "warn").mockImplementation(() => {});
    answer(good);
    expect(await verifyTurnstile("token", "live")).toBe(true);
    for (const bad of [{ ...good, action: "login" }, { ...good, hostname: "localhost" }, { success: false, "error-codes": ["timeout-or-duplicate"] }]) {
      answer(bad);
      expect(await verifyTurnstile("token", "live"), JSON.stringify(bad)).toBe(false);
    }
  });

  it("refuses when Cloudflare does not answer, or without a key or token", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    answer({}, 500);
    expect(await verifyTurnstile("token", "live")).toBe(false);
    answer(good);
    expect(await verifyTurnstile("token", "")).toBe(false);
    expect(await verifyTurnstile("", "live")).toBe(false);
    expect(await verifyTurnstile(null, "live")).toBe(false);
  });

  it("never accepts the test secret in production", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    answer({ success: true });
    expect(await verifyTurnstile("token", TEST_SECRET)).toBe(true);
    vi.stubEnv("VERCEL_ENV", "production");
    expect(await verifyTurnstile("token", TEST_SECRET)).toBe(false);
  });
});

describe("free-check form", () => {
  it("maps core's refusals (REQ-10, REQ-11)", () => {
    expect(refusal(429, { reason: "client_limit" })).toBe("client_limit");
    expect(refusal(409, { properties: { reason: "free_tool_paused" } })).toBe("paused");
    expect(refusal(409, { reason: "free_tool_disabled" })).toBe("unavailable");
    expect(refusal(422, {})).toBe("domain");
    expect(refusal(500, undefined)).toBe("unavailable");
  });

  it("needs something shaped like an email (REQ-17)", () => {
    for (const ok of ["ana@example.com", "a.b+c@mail.example.ch"]) expect(isEmail(ok), ok).toBe(true);
    for (const bad of ["", "ana", "ana@example", "a b@example.com", "a@b.com,c@d.com", `${"a".repeat(250)}@b.com`]) expect(isEmail(bad), bad).toBe(false);
  });

  it("lists the 12 landings in the sitemap only once published (REQ-1, REQ-13)", () => {
    const landings = () => sitemapEntries("https://x.test", []).filter((e) => e.url.includes("/check/"));
    vi.stubEnv("NEXT_PUBLIC_FREE_TOOL", "");
    expect(landings()).toEqual([]);
    vi.stubEnv("NEXT_PUBLIC_FREE_TOOL", "true");
    vi.stubEnv("NEXT_PUBLIC_TURNSTILE_SITE_KEY", "key");
    expect(landings()).toHaveLength(12);
    expect(landings()[0]?.alternates?.languages?.de).toBe("https://x.test/de/check/chatgpt");
    expect(freeToolPublished("true", "")).toBe(false);
  });
});
