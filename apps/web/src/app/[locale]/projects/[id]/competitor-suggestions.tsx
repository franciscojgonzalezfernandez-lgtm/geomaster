"use client";

import { useTranslations } from "next-intl";
import { useEffect, useRef, useState, useTransition } from "react";

import { ui } from "@/components/ui/styles";
import { useRouter } from "@/i18n/navigation";
import type { CompetitorRow, CompetitorSuggestions } from "@/lib/brands";

/**
 * "Suggest competitors" (onboarding-agent T6, REQ-19): the proposals are a checklist the user edits;
 * only the ticked ones are added. Rows core refuses stay, each with its reason. In the guided first run
 * (T7) the proposals are asked for on arrival (`auto`) and a clean add continues to `doneHref`.
 */
export function CompetitorSuggestionsPanel({
  suggest,
  add,
  full,
  auto = false,
  doneHref,
}: {
  suggest: () => Promise<CompetitorSuggestions>;
  add: (rows: CompetitorRow[]) => Promise<CompetitorRow[]>;
  full: boolean;
  auto?: boolean;
  doneHref?: string;
}) {
  const t = useTranslations("Brands");
  const router = useRouter();
  const started = useRef(false);
  const [result, setResult] = useState<CompetitorSuggestions>({});
  const [added, setAdded] = useState(0);
  const [loading, startLoading] = useTransition();
  const [saving, startSaving] = useTransition();
  const rows = result.rows ?? [];
  const picked = rows.filter((r) => r.picked);

  const load = () =>
    startLoading(async () => {
      setAdded(0);
      setResult(await suggest().catch(() => ({ error: "unavailable" as const })));
    });

  const save = () =>
    startSaving(async () => {
      try {
        const refused = await add(picked);
        if (refused.length === 0 && doneHref) return router.push(doneHref);
        setAdded(picked.length - refused.length);
        // Unticked rows go too: the user decided on the whole list.
        setResult(refused.length > 0 ? { ...result, rows: refused } : {});
      } catch {
        setResult({ ...result, rows: rows.map((r) => (r.picked ? { ...r, error: "generic" } : r)) });
      }
    });

  useEffect(() => {
    if (!auto || full || started.current) return; // React runs effects twice in development; this one is billed
    started.current = true;
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- once on arrival; `load` is a new function every render
  }, [auto, full]);

  const edit = (index: number, change: Partial<CompetitorRow>) =>
    setResult({ ...result, rows: rows.map((r, i) => (i === index ? { ...r, error: undefined, ...change } : r)) });

  return (
    <section aria-labelledby="suggest-competitors" className={`flex flex-col gap-4 ${ui.card}`}>
      <div className="flex flex-col gap-1">
        <h3 id="suggest-competitors" className="font-semibold">
          {t("suggest.title")}
        </h3>
        <p className={ui.muted}>{t("suggest.intro")}</p>
      </div>
      <div role="status" className="text-sm text-fg-2 empty:hidden">
        {loading && t("suggest.loading")}
        {!loading && result.rows?.length === 0 && t("suggest.none")}
        {!loading && added > 0 && t("suggest.added", { count: added })}
      </div>
      {!loading && result.error && (
        <p role="alert" className={ui.error}>
          {result.error === "limit" ? t("errors.limit", { allowed: result.allowed ?? 0 }) : t("suggest.unavailable")}
        </p>
      )}
      {!loading && rows.length > 0 ? (
        <form action={save} className="flex flex-col gap-4">
          {result.siteRead === false && <p className={ui.muted}>{t("suggest.siteNotRead")}</p>}
          <ul className="flex flex-col gap-3">
            {rows.map((r, i) => (
              <li key={i} className="flex flex-col gap-1">
                <div className="flex items-center gap-3">
                  <input
                    type="checkbox"
                    checked={r.picked}
                    disabled={saving}
                    onChange={(e) => edit(i, { picked: e.target.checked })}
                    aria-label={t("suggest.pick", { brand: r.name })}
                    className="size-5 shrink-0"
                  />
                  <div className="grid min-w-0 flex-1 gap-2 sm:grid-cols-2">
                    <input
                      value={r.name}
                      required={r.picked}
                      maxLength={120}
                      disabled={saving}
                      onChange={(e) => edit(i, { name: e.target.value })}
                      aria-label={t("suggest.nameLabel", { row: i + 1 })}
                      aria-invalid={r.error ? true : undefined}
                      aria-describedby={r.error ? `suggestion-${i}-error` : undefined}
                      className={`${ui.input} min-w-0`}
                    />
                    <input
                      value={r.domain}
                      maxLength={253}
                      disabled={saving}
                      placeholder="example.ch"
                      onChange={(e) => edit(i, { domain: e.target.value })}
                      aria-label={t("suggest.domainLabel", { row: i + 1 })}
                      className={`${ui.input} min-w-0`}
                    />
                  </div>
                </div>
                {r.error && (
                  <p id={`suggestion-${i}-error`} role="alert" className={`${ui.error} pl-8`}>
                    {t(`errors.${r.error}`, { allowed: r.allowed ?? 0 })}
                  </p>
                )}
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap items-center gap-4">
            <button type="submit" disabled={saving || picked.length === 0} className={ui.buttonPrimary}>
              {saving ? t("adding") : t("suggest.add")}
            </button>
            <button type="button" disabled={saving} onClick={() => setResult({})} className="text-sm text-fg-2 underline underline-offset-4 hover:text-fg">
              {t("suggest.discard")}
            </button>
          </div>
        </form>
      ) : (
        <div>
          <button type="button" disabled={loading || full} onClick={load} className={ui.buttonSecondary}>
            {t("suggest.button")}
          </button>
        </div>
      )}
    </section>
  );
}
