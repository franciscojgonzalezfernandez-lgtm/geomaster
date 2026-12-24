import { NextResponse, type NextRequest } from "next/server";

import { emailKind, unsubscribeWithToken } from "@/lib/notifications";
import { siteUrl } from "@/lib/site";

/** One-click unsubscribe from the mail client itself (RFC 8058, specs/notifications REQ-8). */
export async function POST(request: NextRequest) {
  try {
    const { searchParams } = request.nextUrl;
    const known = await unsubscribeWithToken(searchParams.get("token"), emailKind(searchParams.get("kind")));
    return new NextResponse(null, { status: known ? 200 : 404 });
  } catch (error) {
    console.error("unsubscribe failed", { error: error instanceof Error ? error.message : "unknown" });
    return new NextResponse(null, { status: 502 });
  }
}

/** Clients without one-click open the address instead: they get the page that asks first. */
export function GET(request: NextRequest) {
  return NextResponse.redirect(`${siteUrl()}/unsubscribe${request.nextUrl.search}`, 303);
}
