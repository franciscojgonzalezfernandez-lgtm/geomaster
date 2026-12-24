import { NextResponse, type NextRequest } from "next/server";

import { deliverNotification } from "@/lib/notifications";

/**
 * Core asks here for one claimed notification to be sent (specs/notifications T2). The body is only its
 * id, so a caller can choose neither the recipient nor the content. 204 sent, 410 nothing to send,
 * 502 not sent and worth retrying.
 */
export async function POST(request: NextRequest) {
  const body: unknown = await request.json().catch(() => null);
  const id = typeof body === "object" && body !== null && "id" in body ? body.id : null;
  try {
    return new NextResponse(null, { status: (await deliverNotification(id)) ? 204 : 410 });
  } catch (error) {
    console.error("notification not sent", { id, error: error instanceof Error ? error.message : "unknown" });
    return new NextResponse(null, { status: 502 });
  }
}
