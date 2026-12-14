import type { components } from "@geomaster/api-contract";
import { getPlan, type PlanId } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";

import { ui } from "@/components/ui/styles";
import type { coreFor } from "@/lib/core";

import { addAlias, addCompetitor, addSuggestedCompetitors, deleteAlias, deleteCompetitor, renameBrand, suggestCompetitors } from "./actions";
import { AliasForm, CompetitorForm, RenameForm } from "./brand-forms";
import { CompetitorSuggestionsPanel } from "./competitor-suggestions";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Brand = components["schemas"]["BrandResponse"];

/**
 * Brands editor (extraction-analysis T10, REQ-1..REQ-3, REQ-23): own brand name and aliases,
 * competitors within the plan's `competitorsPerDomain`. Mentions are re-resolved by core after each edit.
 */
export async function BrandsEditor({ core, locale, projectId }: { core: Core; locale: string; projectId: string }) {
  const path = { params: { path: { projectId } } };
  const [t, brands, account] = await Promise.all([
    getTranslations("Brands"),
    core.GET("/v1/projects/{projectId}/brands", path),
    core.GET("/v1/account"),
  ]);
  if (!brands.data?.own) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const own = brands.data.own;
  const competitors = brands.data.competitors ?? [];
  const allowed = getPlan((account.data?.planId ?? "free") as PlanId).competitorsPerDomain;
  const full = allowed !== null && competitors.length >= allowed;

  return (
    <section aria-labelledby="brands-heading" className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <h2 id="brands-heading" className={ui.h2}>
          {t("title")}
        </h2>
        <p className={ui.muted}>{t("intro")}</p>
      </div>

      <BrandCard brand={own} locale={locale} projectId={projectId} heading={t("ownTitle")} />

      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h3 className="text-sm font-semibold tracking-wide text-fg-2 uppercase">{t("competitorsTitle")}</h3>
        {allowed !== null && <p className={ui.muted}>{t("usage", { used: competitors.length, allowed })}</p>}
      </div>
      {competitors.length === 0 ? (
        <p className={ui.muted}>{t("competitorsEmpty")}</p>
      ) : (
        <ul className="grid gap-3">
          {competitors.map((c) => (
            <li key={c.id}>
              <BrandCard brand={c} locale={locale} projectId={projectId} />
            </li>
          ))}
        </ul>
      )}
      {full && <p className={ui.muted}>{t("errors.limit", { allowed: allowed ?? 0 })}</p>}
      <CompetitorSuggestionsPanel
        suggest={suggestCompetitors.bind(null, locale, projectId)}
        add={addSuggestedCompetitors.bind(null, locale, projectId)}
        full={full}
      />
      <CompetitorForm action={addCompetitor.bind(null, locale, projectId)} full={full} />
    </section>
  );
}

async function BrandCard({ brand, locale, projectId, heading }: { brand: Brand; locale: string; projectId: string; heading?: string }) {
  const t = await getTranslations("Brands");
  const id = brand.id!;
  const name = brand.name ?? "";
  return (
    <div className={`${ui.card} flex flex-col gap-4`}>
      {heading && <h3 className="font-semibold">{heading}</h3>}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <RenameForm action={renameBrand.bind(null, locale, projectId, id)} name={name} label={t("name")} />
        {brand.kind !== "own" && (
          <form action={deleteCompetitor.bind(null, locale, projectId, id)}>
            <button
              type="submit"
              aria-label={t("competitorDeleteLabel", { brand: name })}
              className="text-sm text-fg-2 underline underline-offset-4 hover:text-bad"
            >
              {t("delete")}
            </button>
          </form>
        )}
      </div>
      <div className="flex flex-col gap-2">
        <p className="text-sm font-medium">{t("aliasesTitle")}</p>
        {(brand.aliases ?? []).length === 0 ? (
          <p className={ui.muted}>{t("aliasesEmpty")}</p>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {(brand.aliases ?? []).map((a) => (
              <li key={a.id} className={`${ui.chip} inline-flex items-center gap-2`}>
                <span>
                  <span className="sr-only">{t(`kinds.${a.kind === "domain" ? "domain" : "name"}`)}: </span>
                  {a.value}
                </span>
                <form action={deleteAlias.bind(null, locale, projectId, id, a.id!)}>
                  <button
                    type="submit"
                    aria-label={t("aliasDeleteLabel", { alias: a.value ?? "", brand: name })}
                    className="text-fg-3 hover:text-bad"
                  >
                    ×
                  </button>
                </form>
              </li>
            ))}
          </ul>
        )}
        <AliasForm action={addAlias.bind(null, locale, projectId, id)} brand={name} />
      </div>
    </div>
  );
}
