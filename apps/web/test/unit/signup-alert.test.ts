import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { query, sendEmail } = vi.hoisted(() => ({ query: vi.fn(), sendEmail: vi.fn() }));
vi.mock("@/lib/db", () => ({ db: { query } }));
vi.mock("@/lib/email", async (original) => ({ ...(await original<object>()), sendEmail }));

import { opsEmails } from "@/lib/ops";
import { freeCheckAlertEmail, sendSignupAlert, signupAlertEmail } from "@/lib/signup-alert";

const signup = { email: "ana@example.com", step: "link_requested", locale: "de" } as const;

describe("sign-up alert (accounts-projects REQ-22)", () => {
  beforeEach(() => {
    vi.stubEnv("OPS_EMAILS", " Owner@example.com, second@example.com ");
    query.mockReset().mockResolvedValue({ rows: [], rowCount: 0 });
    sendEmail.mockReset().mockResolvedValue(undefined);
  });
  afterEach(() => vi.unstubAllEnvs());

  it("says who, whether the address is confirmed and the language, in all four languages", async () => {
    const subjects = new Set<string>();
    for (const locale of ["en", "de", "fr", "es"] as const) {
      const asked = await signupAlertEmail(signup, locale, "https://x.test");
      const created = await signupAlertEmail({ ...signup, step: "account_created" }, locale, "https://x.test");
      expect(asked.text).toContain("ana@example.com");
      expect(asked.text).not.toBe(created.text);
      subjects.add(asked.subject);
    }
    expect(subjects.size).toBe(4);
    expect((await signupAlertEmail(signup, "es", "https://x.test")).text).toContain("Idioma: alemán");
  });

  it("writes to every operator, with one key per person whichever step comes first", async () => {
    await sendSignupAlert(signup);
    await sendSignupAlert({ ...signup, step: "account_created" });
    expect(sendEmail.mock.calls.map((c) => c[0])).toEqual(["owner@example.com", "second@example.com", "owner@example.com", "second@example.com"]);
    const keys = sendEmail.mock.calls.map((c) => c[3].idempotencyKey);
    expect(new Set(keys).size).toBe(2);
    expect(keys.join()).not.toContain("ana@");
  });

  it("stays silent when somebody with an account signs in", async () => {
    query.mockResolvedValue({ rows: [{ locale: "en" }], rowCount: 1 });
    await sendSignupAlert(signup);
    expect(sendEmail).not.toHaveBeenCalled();
  });

  it("sends nothing without operators", async () => {
    vi.stubEnv("OPS_EMAILS", "");
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    await sendSignupAlert(signup);
    expect(sendEmail).not.toHaveBeenCalled();
    expect(warn).toHaveBeenCalledOnce();
    expect(opsEmails()).toEqual([]);
  });
});

describe("free-check notice (free-tool REQ-17)", () => {
  it("says who checked what and links the result in the visitor's language", async () => {
    const mail = await freeCheckAlertEmail({ email: "ana@example.com", domain: "<b>x.ch", engine: "Gemini", locale: "fr", checkId: "id-1" }, "es", "https://x.test");
    expect(mail.subject).toBe("Comprobación gratis: <b>x.ch (ana@example.com)");
    expect(mail.text).toContain("Herramienta gratis, Gemini. Idioma de la página: francés.");
    expect(mail.text).toContain("https://x.test/fr/check/result/id-1");
    expect(mail.html).not.toContain("<b>x.ch");
  });
});
