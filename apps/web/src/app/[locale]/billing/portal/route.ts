import { NextResponse, type NextRequest } from "next/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { coreFor } from "@/lib/core";
import { db } from "@/lib/db";
import { getSession } from "@/lib/session";
import { siteUrl } from "@/lib/site";
import { billingEnabled, portalUrl } from "@/lib/stripe";

/** "Manage subscription" (specs/billing T8, REQ-20, REQ-22): owners go to the Stripe Customer Portal. */
export async function POST(_request: NextRequest, { params }: { params: Promise<{ locale: string }> }) {
  const { locale: raw } = await params;
  const locale = isAppLocale(raw) ? raw : routing.defaultLocale;
  const billingPage = `${siteUrl()}/${locale}/settings/billing`;
  const session = await getSession();
  if (!session) return NextResponse.redirect(`${siteUrl()}/${locale}/signin`, 303);
  if (!billingEnabled()) return NextResponse.redirect(billingPage, 303);

  const core = await coreFor(session);
  const [{ data: account }, { data: current }] = await Promise.all([core.GET("/v1/account"), core.GET("/v1/billing")]);
  const { rows } = await db.query<{ role: string }>(
    "SELECT role FROM account_member WHERE account_id = $1 AND user_id = $2",
    [account?.id, session.user.id],
  );
  const customer = current?.subscription?.stripeCustomerId;
  if (rows[0]?.role !== "owner" || !customer) return NextResponse.redirect(billingPage, 303);
  return NextResponse.redirect(await portalUrl(customer, locale, billingPage), 303);
}
