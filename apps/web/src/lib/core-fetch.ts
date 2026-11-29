/**
 * Fetch for calls to core that waits while core boots. Core runs on one Fly machine that can be
 * stopped (the Fly org is still on the free trial, which stops machines 5 minutes after each start).
 * The Fly proxy then starts it on the next request, and until Spring is up (about 30 s) the proxy
 * answers 502/503 or the connection fails. Those mean the request never reached core, so they are
 * safe to retry, POSTs included. 504 is not retried: core may already have done the work.
 */
export type ColdStartOptions = {
  /** Give up after this long and return the last response (or rethrow the last error). */
  maxWaitMs?: number;
  /** Injected for tests. */
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
  fetchImpl?: (input: Request) => Promise<Response>;
};

const RETRY_STATUSES = new Set([502, 503]);
const DELAYS_MS = [1_000, 2_000, 4_000, 5_000];

export function coldStartFetch(options: ColdStartOptions = {}): (input: Request) => Promise<Response> {
  const maxWaitMs = options.maxWaitMs ?? 45_000;
  const sleep = options.sleep ?? ((ms: number) => new Promise<void>((r) => setTimeout(r, ms)));
  const now = options.now ?? Date.now;
  const fetchImpl = options.fetchImpl ?? ((input: Request) => fetch(input));

  return async (input: Request) => {
    const start = now();
    for (let attempt = 0; ; attempt++) {
      // A Request body can be read once: send a clone so the original stays available for a retry.
      const delay = DELAYS_MS[Math.min(attempt, DELAYS_MS.length - 1)];
      const canRetry = now() - start + delay <= maxWaitMs;
      try {
        const res = await fetchImpl(input.clone());
        if (!RETRY_STATUSES.has(res.status) || !canRetry) {
          return res;
        }
      } catch (err) {
        if (!canRetry) {
          throw err;
        }
      }
      await sleep(delay);
    }
  };
}
