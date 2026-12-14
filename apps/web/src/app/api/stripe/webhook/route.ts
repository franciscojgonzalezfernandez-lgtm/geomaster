import { parseLookupKey } from "@geomaster/plans";
import { NextResponse, type NextRequest } from "next/server";
import type Stripe from "stripe";

import { coreForAccountOwner } from "@/lib/core";
import { stripe } from "@/lib/stripe";
import { HANDLED, subscriptionIdOf } from "@/lib/stripe-events";

/**
 * Stripe webhook (specs/billing T7, REQ-13..16): verifies the signature, re-reads the subscription
 * from Stripe so the latest state wins, and forwards a snapshot to core as an owner of the account.
 * 400 for a bad signature, 503 when core did not take the snapshot (Stripe retries for days), 200
 * once it is applied, or when a retry could not change the outcome.
 */
export async function POST(request: NextRequest) {
  const secret = process.env.STRIPE_WEBHOOK_SECRET;
  const signature = request.headers.get("stripe-signature");
  if (!secret || !signature) return new NextResponse("missing signature", { status: 400 });

  let event: Stripe.Event;
  try {
    event = await stripe().webhooks.constructEventAsync(await request.text(), signature, secret);
  } catch {
    return new NextResponse("invalid signature", { status: 400 });
  }
  if (!HANDLED.has(event.type)) return NextResponse.json({ ignored: event.type });

  const subscriptionId = subscriptionIdOf(event);
  if (!subscriptionId) return NextResponse.json({ ignored: "no subscription" });

  const subscription = await stripe().subscriptions.retrieve(subscriptionId);
  const accountId = subscription.metadata.account_id;
  const item = subscription.items.data[0];
  const price = item?.price;
  const parsed = price?.lookup_key ? parseLookupKey(price.lookup_key) : null;
  if (!accountId || !parsed) {
    // Not one of ours (or a hand-made price): never retry-loop on it.
    console.error("stripe webhook: subscription without account or GEOMASTER price", { event: event.id, subscriptionId });
    return NextResponse.json({ ignored: "unknown subscription" });
  }

  const core = await coreForAccountOwner(accountId);
  if (!core) return NextResponse.json({ ignored: "account has no owner" });

  const periodEnd = item.current_period_end;
  const customer = typeof subscription.customer === "string" ? subscription.customer : subscription.customer.id;
  let response: Response;
  try {
    ({ response } = await core.PUT("/v1/billing/subscription", {
      body: {
        eventId: event.id,
        eventType: event.type,
        eventCreated: new Date(event.created * 1000).toISOString(),
        customerId: customer,
        subscriptionId: subscription.id,
        status: subscription.status,
        planId: parsed.planId,
        billingInterval: parsed.interval,
        currency: parsed.currency.toLowerCase(),
        currentPeriodEnd: periodEnd ? new Date(periodEnd * 1000).toISOString() : undefined,
        cancelAtPeriodEnd: subscription.cancel_at_period_end,
      },
    }));
  } catch {
    return new NextResponse("core unreachable", { status: 503 });
  }
  if (!response.ok) {
    console.error("stripe webhook: core rejected snapshot", { event: event.id, status: response.status });
    // Only 422 (an invalid snapshot) is final. An expired key or a permission problem is fixable,
    // and acknowledging it would leave a customer who paid without the plan.
    if (response.status !== 422) return new NextResponse("core rejected the snapshot", { status: 503 });
  }
  return NextResponse.json({ received: true });
}
