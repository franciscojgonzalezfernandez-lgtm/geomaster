import { TURNSTILE_ACTION } from "./turnstile-action";

interface Turnstile {
  render(
    container: HTMLElement,
    options: {
      sitekey: string;
      action: string;
      language: string;
      execution: "execute";
      appearance: "interaction-only";
      callback: (token: string) => void;
      "error-callback": () => boolean;
      "timeout-callback": () => void;
    },
  ): string | undefined;
  execute(widget: string): void;
  remove(widget: string): void;
}

declare global {
  interface Window {
    turnstile?: Turnstile;
  }
}

const SCRIPT = "https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit";

let loading: Promise<Turnstile> | null = null;

/** Loads Cloudflare's script once, the first time the visitor uses the form (REQ-3). A failed load can be retried. */
export function loadTurnstile(): Promise<Turnstile> {
  loading ??= new Promise<Turnstile>((resolve, reject) => {
    const script = document.createElement("script");
    script.src = SCRIPT;
    script.async = true;
    script.onload = () => (window.turnstile ? resolve(window.turnstile) : reject(new Error("turnstile missing")));
    script.onerror = () => {
      script.remove();
      reject(new Error("turnstile not loaded"));
    };
    document.head.append(script);
  }).catch((e: unknown) => {
    loading = null;
    throw e;
  });
  return loading;
}

/**
 * One fresh token for one submission: tokens are single-use, so each attempt gets its own widget. It
 * stays invisible unless Cloudflare needs the visitor to click.
 */
export async function turnstileToken(container: HTMLElement, sitekey: string, language: string): Promise<string> {
  const turnstile = await loadTurnstile();
  let widget: string | undefined;
  try {
    return await new Promise<string>((resolve, reject) => {
      widget = turnstile.render(container, {
        sitekey,
        action: TURNSTILE_ACTION,
        language,
        execution: "execute",
        appearance: "interaction-only",
        callback: resolve,
        "error-callback": () => {
          reject(new Error("turnstile failed"));
          return true;
        },
        "timeout-callback": () => reject(new Error("turnstile timed out")),
      });
      if (widget) turnstile.execute(widget);
      else reject(new Error("turnstile not rendered"));
    });
  } finally {
    if (widget) turnstile.remove(widget);
  }
}
