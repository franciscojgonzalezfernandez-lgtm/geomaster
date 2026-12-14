import { NextResponse, type NextRequest } from "next/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { billingContext } from "@/lib/billing-context";
import { isDowngrade, isSwitchTarget } from "@/lib/plan-change";
import { getSession } from "@/lib/session";
import { siteUrl } from "@/lib/site";
import { billingEnabled, planChangeUrl } from "@/lib/stripe";

/** Switch plan (specs/billing T13, REQ-22, REQ-33): the owner confirms that one change on Stripe's page. */
export async function POST(request: NextRequest, { params }: { params: Promise<{ locale: string }> }) {
  const { locale: raw } = await params;
  const locale = isAppLocale(raw) ? raw : routing.defaultLocale;
  const billingPage = `${siteUrl()}/${locale}/settings/billing`;
  const session = await getSession();
  if (!session) return NextResponse.redirect(`${siteUrl()}/${locale}/signin`, 303);

  const to = (await request.formData()).get("plan");
  const billing = billingEnabled() && isSwitchTarget(to) ? await billingContext(session) : null;
  const { stripeCustomerId: customer, stripeSubscriptionId: id } = billing?.sub ?? {};
  if (!billing?.switchable || !isSwitchTarget(to) || to === billing.planId || !customer || !id) {
    return NextResponse.redirect(billingPage, 303);
  }
  const changed = to === "free" ? "cancel" : isDowngrade(billing.planId, to) ? "down" : "up";
  const url = await planChangeUrl(
    { customer, id },
    { to, interval: billing.interval },
    locale,
    billingPage,
    `${billingPage}?${new URLSearchParams({ changed, to })}`,
  );
  return NextResponse.redirect(url, 303);
}
