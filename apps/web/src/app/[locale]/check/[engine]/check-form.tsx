"use client";

import { useLocale, useTranslations } from "next-intl";
import { useRef, useState, useTransition, type FormEvent } from "react";

import { Select } from "@/components/ui/select";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { OFFER_SIGN_UP, type FreeCheckError, type FreeCheckState } from "@/lib/free-tool/errors";
import { loadTurnstile, turnstileToken } from "@/lib/free-tool/turnstile-client";

type Props = {
  engine: string;
  countries: { code: string; name: string }[];
  action: (token: string, form: FormData) => Promise<FreeCheckState>;
};

/** Domain, country and email of a free check (REQ-2, REQ-17). A token is asked for on each submission. */
export function CheckForm({ engine, countries, action }: Props) {
  const t = useTranslations("FreeTool");
  const locale = useLocale();
  const challenge = useRef<HTMLDivElement>(null);
  const [error, setError] = useState<FreeCheckError | null>(null);
  const [pending, startTransition] = useTransition();

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setError(null);
    startTransition(async () => {
      let token: string;
      try {
        token = await turnstileToken(challenge.current!, process.env.NEXT_PUBLIC_TURNSTILE_SITE_KEY ?? "", locale);
      } catch {
        setError("verification");
        return;
      }
      const state = await action(token, form);
      if (state?.error) setError(state.error);
    });
  }

  const invalid = (field: FreeCheckError) => (error === field ? { "aria-invalid": true, "aria-describedby": "check-error" } : {});
  return (
    <form
      onSubmit={submit}
      // Cloudflare's script loads with the first use of the form, never with the page (REQ-3).
      onFocus={() => void loadTurnstile().catch(() => undefined)}
      className={`${ui.card} flex flex-col gap-4 p-5 sm:p-6`}
    >
      <div className="flex flex-col gap-1">
        <label htmlFor="check-domain" className="text-sm font-medium">
          {t("domain")}
        </label>
        <input id="check-domain" name="domain" required maxLength={253} inputMode="url" autoComplete="url" autoCapitalize="none" spellCheck={false} placeholder={t("domainPlaceholder")} className={`${ui.input} font-data`} {...invalid("domain")} />
      </div>
      <Select id="check-country" name="country" label={t("country")} value="CH" options={countries.map((c) => ({ value: c.code, label: c.name, lead: <span className="font-data text-xs text-fg-3">{c.code}</span> }))} />
      <div className="flex flex-col gap-1">
        <label htmlFor="check-email" className="text-sm font-medium">
          {t("email")}
        </label>
        <input id="check-email" name="email" type="email" required maxLength={254} autoComplete="email" className={ui.input} {...invalid("email")} />
        <p className="text-xs text-fg-3">
          {t("emailNote")}{" "}
          <Link href="/legal/privacy" className="underline underline-offset-4">
            {t("privacy")}
          </Link>
        </p>
      </div>
      <div ref={challenge} className="empty:hidden" />
      {error && (
        <p id="check-error" role="alert" className={ui.error}>
          {t(`errors.${error}`)}{" "}
          {OFFER_SIGN_UP.includes(error) && (
            <Link href="/signin" className="font-semibold text-fg underline underline-offset-4">
              {t("signUp")}
            </Link>
          )}
        </p>
      )}
      <button type="submit" disabled={pending} className={`${ui.buttonPrimary} py-3 text-base`}>
        {pending ? t("checking") : t("submit", { engine })}
      </button>
    </form>
  );
}
