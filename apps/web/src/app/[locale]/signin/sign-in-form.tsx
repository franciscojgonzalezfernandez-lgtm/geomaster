"use client";

import { useLocale, useTranslations } from "next-intl";
import { useId, useState, useTransition } from "react";

import { ui } from "@/components/ui/styles";
import { authClient } from "@/lib/auth-client";


export function SignInForm({ googleEnabled }: { googleEnabled: boolean }) {
  const t = useTranslations("SignIn");
  const locale = useLocale();
  const emailId = useId();
  const [email, setEmail] = useState("");
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState(false);
  const [pending, startTransition] = useTransition();
  // The locale prefix makes the magic-link email and the landing page use this language.
  const defaultCallback = `/${locale}/projects`;
  // `?next=` brings the user back to a same-site path after sign-in, e.g. checkout from the pricing page.
  const callbackURL = () => {
    const next = new URLSearchParams(window.location.search).get("next");
    return next && next.startsWith(`/${locale}/`) && !next.startsWith("//") ? next : defaultCallback;
  };

  function sendLink(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(false);
    startTransition(async () => {
      const { error } = await authClient.signIn.magicLink({ email, callbackURL: callbackURL() });
      if (error) setError(true);
      else setSentTo(email);
    });
  }

  if (sentTo) {
    return (
      <div role="status" className="flex flex-col gap-3">
        <h2 className={ui.h2}>{t("checkTitle")}</h2>
        <p className="text-fg-2">{t("checkBody", { email: sentTo })}</p>
        <button type="button" onClick={() => setSentTo(null)} className="self-start text-sm font-semibold text-fg underline underline-offset-4">
          {t("useDifferent")}
        </button>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6">
      <form onSubmit={sendLink} className="flex flex-col gap-3">
        <label htmlFor={emailId} className="text-sm font-medium text-fg-2">
          {t("emailLabel")}
        </label>
        <input
          id={emailId}
          type="email"
          name="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          aria-invalid={error || undefined}
          aria-describedby={error ? `${emailId}-error` : undefined}
          className={ui.input}
        />
        {error && (
          <p id={`${emailId}-error`} role="alert" className={ui.error}>
            {t("error")}
          </p>
        )}
        <button
          type="submit"
          disabled={pending}
          className={`${ui.buttonPrimary} w-full py-2.5`}
        >
          {pending ? t("sending") : t("submit")}
        </button>
      </form>
      {googleEnabled && (
        <>
          <div className="flex items-center gap-3 text-sm text-fg-3" aria-hidden="true">
            <span className="h-px flex-1 bg-line-2" />
            {t("or")}
            <span className="h-px flex-1 bg-line-2" />
          </div>
          <button
            type="button"
            disabled={pending}
            onClick={() => startTransition(async () => void (await authClient.signIn.social({ provider: "google", callbackURL: callbackURL() })))}
            className={`${ui.buttonSecondary} w-full py-2.5`}
          >
            {t("google")}
          </button>
        </>
      )}
    </div>
  );
}
