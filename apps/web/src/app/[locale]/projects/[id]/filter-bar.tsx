"use client";

import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "next/navigation";
import { useTransition } from "react";

import { ui } from "@/components/ui/styles";
import { ENGINES, filterSearch, PERIODS, type Filters } from "@/lib/filters";
import { TOPICS } from "@/lib/scan-errors";

type Option = { value: string; label: string };

/**
 * Result filters (dashboard REQ-15): engine as a segmented control, language, topic and period as
 * selects. Every change rewrites the URL, so a filtered view can be shared and reloaded.
 */
export function FilterBar({ filters, languages, engineNames, showPeriod = true }: { filters: Filters; languages: Option[]; engineNames: Record<string, string>; showPeriod?: boolean }) {
  const t = useTranslations("Filters");
  const tTopic = useTranslations("Project.topics");
  const router = useRouter();
  const pathname = usePathname();
  const [pending, startTransition] = useTransition();

  const apply = (next: Partial<Filters>) =>
    startTransition(() => router.replace(`${pathname}${filterSearch({ ...filters, ...next })}`, { scroll: false }));
  const opt = (v: string) => (v === "" ? undefined : v);

  return (
    <form
      aria-label={t("label")}
      aria-busy={pending}
      className="flex flex-wrap items-end gap-4"
      onSubmit={(e) => e.preventDefault()}
    >
      <fieldset className="flex flex-col gap-1">
        <legend className="mb-1 text-sm font-medium">{t("engine")}</legend>
        <div className="flex overflow-hidden rounded-sm border border-line-2">
          {[{ value: "", label: t("all") }, ...ENGINES.map((e) => ({ value: e, label: engineNames[e] ?? e }))].map((o) => {
            const checked = (filters.engine ?? "") === o.value;
            return (
              <label
                key={o.value || "all"}
                className={`cursor-pointer px-3 py-2 text-sm has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-you ${checked ? "bg-you font-semibold text-you-ink" : "text-fg-2 hover:bg-panel-2"}`}
              >
                <input
                  type="radio"
                  name="engine"
                  value={o.value}
                  checked={checked}
                  onChange={() => apply({ engine: opt(o.value) as Filters["engine"] })}
                  className="sr-only"
                />
                {o.label}
              </label>
            );
          })}
        </div>
      </fieldset>
      <Select
        id="filter-locale"
        label={t("language")}
        value={filters.locale ?? ""}
        options={[{ value: "", label: t("all") }, ...languages]}
        onChange={(v) => apply({ locale: opt(v) as Filters["locale"] })}
      />
      <Select
        id="filter-topic"
        label={t("topic")}
        value={filters.topic ?? ""}
        options={[{ value: "", label: t("all") }, ...TOPICS.map((x) => ({ value: x, label: tTopic(x) }))]}
        onChange={(v) => apply({ topic: opt(v) as Filters["topic"] })}
      />
      {showPeriod && (
        <Select
          id="filter-period"
          label={t("period")}
          value={filters.period}
          options={PERIODS.map((p) => ({ value: p, label: t(`periods.${p}`) }))}
          onChange={(v) => apply({ period: v as Filters["period"] })}
        />
      )}
    </form>
  );
}

function Select({ id, label, value, options, onChange }: { id: string; label: string; value: string; options: Option[]; onChange: (v: string) => void }) {
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)} className={ui.input}>
        {options.map((o) => (
          <option key={o.value || "all"} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </div>
  );
}
