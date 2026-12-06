import { getTranslations } from "next-intl/server";

import { llmsTxt } from "@/lib/blog/feeds";
import { siteUrl } from "@/lib/site";

/** /llms.txt for AI assistants (specs/blog REQ-8), prerendered at build. */
export async function GET() {
  const t = await getTranslations({ locale: "en", namespace: "Metadata" });
  return new Response(llmsTxt(siteUrl(), t("description")), { headers: { "Content-Type": "text/plain; charset=utf-8" } });
}
