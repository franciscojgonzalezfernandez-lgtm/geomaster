"use client";

import { useTranslations } from "next-intl";
import { usePathname, useRouter } from "next/navigation";
import { useTransition } from "react";

import { Select, type SelectOption } from "@/components/ui/select";
import { recSearch, type RecFilters } from "@/lib/recommendations";

/** Recommendation filters (REQ-20): every change rewrites the URL at once, so there is no Apply step. */
export function RecFilterBar({
  filters,
  statuses,
  languages,
  engines,
}: {
  filters: RecFilters;
  statuses: SelectOption[];
  languages: SelectOption[];
  engines: SelectOption[];
}) {
  const t = useTranslations("Recommendations");
  const tFilters = useTranslations("Filters");
  const router = useRouter();
  const pathname = usePathname();
  const [pending, startTransition] = useTransition();
  const apply = (next: Partial<RecFilters>) =>
    startTransition(() => router.replace(`${pathname}${recSearch({ ...filters, ...next })}`, { scroll: false }));
  const opt = <T extends string>(v: string) => (v === "" ? undefined : (v as T));

  return (
    <form aria-label={tFilters("label")} aria-busy={pending} className="flex flex-wrap items-end gap-3" onSubmit={(e) => e.preventDefault()}>
      <Select
        id="rec-status"
        size="sm"
        label={t("filterStatus")}
        value={filters.status ?? ""}
        options={[{ value: "", label: t("filterAll") }, ...statuses]}
        onChange={(v) => apply({ status: opt(v) })}
      />
      {languages.length > 1 && (
        <Select
          id="rec-locale"
          size="sm"
          label={tFilters("language")}
          value={filters.locale ?? ""}
          options={[{ value: "", label: tFilters("all") }, ...languages]}
          onChange={(v) => apply({ locale: opt(v) })}
        />
      )}
      <Select
        id="rec-engine"
        size="sm"
        label={tFilters("engine")}
        value={filters.engine ?? ""}
        options={[{ value: "", label: tFilters("all") }, ...engines]}
        onChange={(v) => apply({ engine: opt(v) })}
      />
    </form>
  );
}
