import { useTranslations } from "next-intl";

import { suggestionsDocument } from "@/lib/search-suggestions";

/**
 * Google Search Suggestions next to a grounded Gemini answer (specs/web-design REQ-11, FR-SCN-07).
 * Google's terms require its `searchEntryPoint.renderedContent` to be shown as delivered, so it is
 * not restyled: it renders in a sandboxed iframe without scripts or same-origin access, which keeps
 * its CSS out of the page and any markup in it away from the session. Its own light/dark styles
 * follow our theme through `color-scheme` on the iframe. Links open Google in a new tab.
 */
export function SearchSuggestions({ html, height = 64 }: { html: string | null | undefined; height?: number }) {
  const t = useTranslations("SearchSuggestions");
  if (!html?.trim()) return null;
  return (
    <aside className="flex flex-col gap-1.5" aria-label={t("label")}>
      <p className="text-xs text-fg-3">{t("label")}</p>
      <iframe
        title={t("label")}
        srcDoc={suggestionsDocument(html)}
        sandbox="allow-popups allow-popups-to-escape-sandbox"
        referrerPolicy="no-referrer"
        loading="lazy"
        style={{ height }}
        className="w-full rounded-sm border-0 [color-scheme:light] dark:[color-scheme:dark]"
      />
    </aside>
  );
}
