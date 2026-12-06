import type Stripe from "stripe";

/** Events that can change a subscription; everything else is acknowledged and ignored. */
export const HANDLED = new Set([
  "checkout.session.completed",
  "customer.subscription.created",
  "customer.subscription.updated",
  "customer.subscription.deleted",
  "customer.subscription.paused",
  "customer.subscription.resumed",
  "invoice.paid",
  "invoice.payment_failed",
]);

/** The subscription an event is about, whatever its object type. */
export function subscriptionIdOf(event: Stripe.Event): string | null {
  const object = event.data.object as unknown as Record<string, unknown>;
  if (event.type.startsWith("customer.subscription.")) return object.id as string;
  if (event.type === "checkout.session.completed") return (object.subscription as string | null) ?? null;
  if (event.type.startsWith("invoice.")) {
    // API 2025+ moved it under parent.subscription_details; older payloads have it at the top level.
    const parent = object.parent as { subscription_details?: { subscription?: string } } | null | undefined;
    return parent?.subscription_details?.subscription ?? (object.subscription as string | null) ?? null;
  }
  return null;
}
