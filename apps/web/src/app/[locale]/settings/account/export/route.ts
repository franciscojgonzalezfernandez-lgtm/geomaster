import { NextResponse, type NextRequest } from "next/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { exportFileName } from "@/lib/account-settings";
import { coreFor } from "@/lib/core";
import { getSession } from "@/lib/session";
import { siteUrl } from "@/lib/site";

/** Streams core's export as a file (specs/accounts-projects REQ-20); core checks that the caller is an owner. */
export async function GET(_request: NextRequest, { params }: { params: Promise<{ locale: string }> }) {
  const { locale: raw } = await params;
  const locale = isAppLocale(raw) ? raw : routing.defaultLocale;
  const session = await getSession();
  if (!session) return NextResponse.redirect(`${siteUrl()}/${locale}/signin`, 303);
  try {
    const core = await coreFor(session);
    const { data, response } = await core.GET("/v1/account/export", { parseAs: "stream" });
    if (response.ok && data) {
      return new NextResponse(data as ReadableStream, {
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Content-Disposition": `attachment; filename="${exportFileName(new Date())}"`,
          "Cache-Control": "no-store",
        },
      });
    }
    console.error(`[account] export failed: core answered ${response.status}`);
  } catch (e) {
    console.error(`[account] export failed: ${e instanceof Error ? e.message : String(e)}`);
  }
  return NextResponse.redirect(`${siteUrl()}/${locale}/settings/account?error=export`, 303);
}
