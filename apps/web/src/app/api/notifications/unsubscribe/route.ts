import { NextResponse, type NextRequest } from "next/server";

import { unsubscribeFromScans } from "@/lib/notifications";
import { siteUrl } from "@/lib/site";

/** One-click unsubscribe from the mail client itself (RFC 8058, specs/notifications REQ-8). */
export async function POST(request: NextRequest) {
  try {
    const known = await unsubscribeFromScans(request.nextUrl.searchParams.get("token"));
    return new NextResponse(null, { status: known ? 200 : 404 });
  } catch (error) {
    console.error("unsubscribe failed", { error: error instanceof Error ? error.message : "unknown" });
    return new NextResponse(null, { status: 502 });
  }
}

/** Clients without one-click open the address instead: they get the page that asks first. */
export function GET(request: NextRequest) {
  const token = request.nextUrl.searchParams.get("token") ?? "";
  return NextResponse.redirect(`${siteUrl()}/unsubscribe?token=${encodeURIComponent(token)}`, 303);
}
