import { defaultCurrency, isCurrency, isPaidPlanId, type BillingInterval } from "@geomaster/plans";
import { NextResponse, type NextRequest } from "next/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { coreFor } from "@/lib/core";
import { db } from "@/lib/db";
import { getSession } from "@/lib/session";
import { siteUrl } from "@/lib/site";
import { billingEnabled, CHECKOUT_LOCALE, LIVE_STATUSES, openEarlyBirdCoupon, portalUrl, priceFor, stripe } from "@/lib/stripe";

/**
 * "Choose plan" from the pricing page (specs/billing T6, REQ-7..12, REQ-22). Signed out: sign in
 * first and come back here. Signed in as an owner: Stripe Checkout, or the Customer Portal when a
 * subscription is already live. It lives under the locale so the magic-link email and Checkout
 * speak the visitor's language.
 */
export async function GET(request: NextRequest, { params }: { params: Promise<{ locale: string }> }) {
  const { locale: raw } = await params;
  const locale = isAppLocale(raw) ? raw : routing.defaultLocale;
  const base = siteUrl();
  const query = request.nextUrl.searchParams;
  const plan = query.get("plan") ?? "";
  const currencyParam = query.get("currency") ?? undefined;
  const currency = isCurrency(currencyParam) ? currencyParam : defaultCurrency(locale);
  const interval: BillingInterval = query.get("interval") === "year" ? "year" : "month";
  const pricing = `${base}/${locale}/pricing`;

  if (!isPaidPlanId(plan) || !billingEnabled()) {
    return NextResponse.redirect(pricing, 303);
  }

  const session = await getSession();
  if (!session) {
    const next = `/${locale}/billing/checkout?${new URLSearchParams({ plan, interval, currency })}`;
    return NextResponse.redirect(`${base}/${locale}/signin?${new URLSearchParams({ next })}`, 303);
  }

  const core = await coreFor(session);
  const [{ data: account }, { data: current }] = await Promise.all([core.GET("/v1/account"), core.GET("/v1/billing")]);
  const accountId = account?.id;
  const { rows } = await db.query<{ role: string }>(
    "SELECT role FROM account_member WHERE account_id = $1 AND user_id = $2",
    [accountId, session.user.id],
  );
  if (!accountId || rows[0]?.role !== "owner") {
    return NextResponse.redirect(`${base}/${locale}/settings/billing?error=owner`, 303);
  }

  const subscription = current?.subscription;
  const customer = subscription?.stripeCustomerId ?? undefined;
  if (customer && subscription?.status && LIVE_STATUSES.has(subscription.status)) {
    return NextResponse.redirect(await portalUrl(customer, locale, `${base}/${locale}/settings/billing`), 303);
  }

  const [price, earlyBird] = await Promise.all([priceFor(plan, currency, interval), openEarlyBirdCoupon()]);
  const minute = Math.floor(Date.now() / 60_000);
  const checkout = await stripe().checkout.sessions.create(
    {
      mode: "subscription",
      line_items: [{ price: price.id, quantity: 1 }],
      client_reference_id: accountId,
      metadata: { account_id: accountId },
      subscription_data: { metadata: { account_id: accountId } },
      ...(customer ? { customer, customer_update: { address: "auto", name: "auto" } } : { customer_email: session.user.email }),
      locale: CHECKOUT_LOCALE[locale],
      billing_address_collection: "required",
      tax_id_collection: { enabled: true },
      automatic_tax: { enabled: process.env.STRIPE_AUTOMATIC_TAX === "true" },
      // Stripe takes either a fixed discount or a promotion-code field, not both.
      ...(earlyBird ? { discounts: [{ coupon: earlyBird }] } : { allow_promotion_codes: true }),
      success_url: `${base}/${locale}/settings/billing?checkout=success`,
      cancel_url: pricing,
    },
    // Stripe rejects a reused key whose parameters changed, so everything that can vary is in it.
    { idempotencyKey: ["checkout", accountId, price.id, locale, earlyBird ?? "-", customer ?? "-", minute].join(":") },
  );
  return NextResponse.redirect(checkout.url ?? pricing, 303);
}
