import { describe, expect, it } from "vitest";

import { coldStartFetch } from "../../src/lib/core-fetch";

function harness(responses: Array<number | Error | Response>, maxWaitMs = 45_000) {
  let clock = 0;
  const bodies: string[] = [];
  const queue = [...responses];
  const fetchImpl = async (req: Request) => {
    bodies.push(await req.text());
    const next = queue.shift();
    if (next instanceof Error) throw next;
    if (next instanceof Response) return next;
    return new Response(null, { status: next });
  };
  const f = coldStartFetch({
    maxWaitMs,
    fetchImpl,
    now: () => clock,
    sleep: async (ms) => {
      clock += ms;
    },
  });
  return { f, bodies, elapsed: () => clock };
}

const post = () => new Request("https://core.test/v1/scans", { method: "POST", body: '{"project":"p"}' });

describe("coldStartFetch", () => {
  it("returns at once when core answers", async () => {
    const h = harness([201]);
    expect((await h.f(post())).status).toBe(201);
    expect(h.elapsed()).toBe(0);
  });

  it("waits through 503s and connection errors while core boots, resending the body", async () => {
    const h = harness([503, new TypeError("fetch failed"), 502, 201]);
    expect((await h.f(post())).status).toBe(201);
    expect(h.bodies).toEqual(Array(4).fill('{"project":"p"}'));
    expect(h.elapsed()).toBe(1_000 + 2_000 + 4_000);
  });

  it("does not retry 504 or client errors", async () => {
    expect((await harness([504, 201]).f(post())).status).toBe(504);
    expect((await harness([404, 201]).f(post())).status).toBe(404);
  });

  it("returns core's own 503 problem at once instead of retrying it", async () => {
    const problem = new Response('{"reason":"suggestions_unavailable"}', {
      status: 503,
      headers: { "content-type": "application/problem+json" },
    });
    const h = harness([problem, 201]);
    expect((await h.f(post())).status).toBe(503);
    expect(h.bodies).toHaveLength(1);
  });

  it("gives up after the wait budget with the last response or error", async () => {
    const h = harness(Array(50).fill(503), 10_000);
    expect((await h.f(post())).status).toBe(503);
    expect(h.elapsed()).toBeLessThanOrEqual(10_000);

    const e = harness(Array(50).fill(new TypeError("fetch failed")), 10_000);
    await expect(e.f(post())).rejects.toThrow("fetch failed");
  });
});
