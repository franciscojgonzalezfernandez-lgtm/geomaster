"use client";

import { useTranslations } from "next-intl";
import { useActionState, useEffect, useRef, useState } from "react";

import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { PROFILE_FIELD_MAX, PROFILE_FIELDS, profileValues, type ProfileFormState, type ProfileValues } from "@/lib/business-profile";

type Shared = {
  action: (prev: ProfileFormState, form: FormData) => Promise<ProfileFormState>;
  skipHref: string;
};

/** Confirm or correct the profile; `confirmed` switches from the onboarding step to plain editing. */
export function ProfileForm({ action, skipHref, initial, confirmed, notice }: Shared & { initial: ProfileValues; confirmed: boolean; notice?: string }) {
  const t = useTranslations("BusinessProfile");
  const [state, formAction, pending] = useActionState(action, {});
  const values = state.values ?? initial;
  return (
    <form action={formAction} className="grid gap-5 sm:grid-cols-2">
      {notice && <p className="text-sm text-fg-2 sm:col-span-2">{notice}</p>}
      {PROFILE_FIELDS.map((f) => {
        const required = f === "brand" || f === "category";
        const invalid = state.error === f;
        const props = {
          id: `profile-${f}`,
          name: f,
          required,
          maxLength: PROFILE_FIELD_MAX,
          defaultValue: values[f],
          "aria-invalid": invalid || undefined,
          "aria-describedby": invalid ? `profile-${f}-hint profile-${f}-error` : `profile-${f}-hint`,
          className: ui.input,
        };
        return (
          <div key={f} className={`flex flex-col gap-1 ${f === "offering" ? "sm:col-span-2" : ""}`}>
            <label htmlFor={props.id} className="font-medium text-fg">
              {t(`fields.${f}`)}
            </label>
            {f === "offering" ? <textarea rows={2} {...props} /> : <input {...props} />}
            <p id={`profile-${f}-hint`} className={ui.muted}>
              {t(`hints.${f}`)}
            </p>
            {invalid && (
              <p id={`profile-${f}-error`} role="alert" className={ui.error}>
                {t(required ? "errors.required" : "errors.tooLong", { max: PROFILE_FIELD_MAX })}
              </p>
            )}
          </div>
        );
      })}
      {state.error === "generic" && (
        <p role="alert" className={`${ui.error} sm:col-span-2`}>
          {t("errors.generic")}
        </p>
      )}
      {state.saved && !pending && (
        <p role="status" className="text-sm text-good sm:col-span-2">
          {t("saved")}
        </p>
      )}
      <div className="flex flex-wrap items-center gap-4 sm:col-span-2">
        <button type="submit" disabled={pending} className={ui.buttonPrimary}>
          {pending ? t("saving") : confirmed ? t("save") : t("confirm")}
        </button>
        {!confirmed && <SkipLink href={skipHref} />}
      </div>
    </form>
  );
}

/**
 * Reads the site once on arrival; the action refreshes the page, which then shows the stored profile.
 * If that fails, the same form opens empty, so the user is never stuck.
 */
export function InferProfile({ infer, domain, ...form }: Shared & { infer: () => Promise<{ error?: "unavailable" }>; domain: string }) {
  const t = useTranslations("BusinessProfile");
  const [failed, setFailed] = useState(false);
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return; // React runs effects twice in development; this one is billed
    started.current = true;
    infer().then(
      (r) => r.error && setFailed(true),
      () => setFailed(true),
    );
  }, [infer]);

  if (failed) return <ProfileForm {...form} initial={profileValues(null)} confirmed={false} notice={t("unavailable")} />;
  return (
    <div className="flex flex-col items-start gap-4">
      <p role="status" className="text-fg-2">
        {t("reading", { domain })}
      </p>
      <SkipLink href={form.skipHref} />
    </div>
  );
}

function SkipLink({ href }: { href: string }) {
  const t = useTranslations("BusinessProfile");
  return (
    <Link href={href} className="text-sm text-fg-2 underline underline-offset-4 hover:text-fg">
      {t("skip")}
    </Link>
  );
}
