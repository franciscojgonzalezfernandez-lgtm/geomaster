"use client";

import { useLocale, useTranslations } from "next-intl";
import { type ReactNode, useId, useState, useTransition } from "react";

import { ui } from "@/components/ui/styles";
import { authClient } from "@/lib/auth-client";
/** Where to land after sign-in: a same-site `?next=` path (e.g. checkout from pricing), else the projects. */
function useCallbackURL() {
  // The locale prefix makes the magic-link email and the landing page use this language.
  const locale = useLocale();
  return () => {
    const next = new URLSearchParams(window.location.search).get("next");
    return next && next.startsWith(`/${locale}/`) && !next.startsWith("//") ? next : `/${locale}/projects`;
  };
}

/**
 * The email form. `children` is the Google option, streamed in by the page: rendering the whole form
 * behind Suspense once put two forms in the page while the stream swapped them (accounts-projects T20).
 */
export function SignInForm({ children }: { children?: ReactNode }) {
  const t = useTranslations("SignIn");
  const emailId = useId();
  const [email, setEmail] = useState("");
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState(false);
  const [pending, startTransition] = useTransition();
  const callbackURL = useCallbackURL();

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
      {children}
    </div>
  );
}

/** "Or continue with Google", only where Google sign-in is configured. */
export function GoogleSignIn() {
  const t = useTranslations("SignIn");
  const callbackURL = useCallbackURL();
  const [pending, startTransition] = useTransition();
  return (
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
  );
}
