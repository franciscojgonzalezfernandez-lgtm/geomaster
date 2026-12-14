#!/usr/bin/env bash
# Builds the GEOMASTER Stripe catalog from packages/plans/plans.json (specs/billing T3, REQ-24).
# Idempotent: run it again after a price change and only what differs is created.
#
#   scripts/stripe-catalog.sh             # test sandbox, Stripe CLI project "geomaster"
#   STRIPE_PROJECT=geomaster-live scripts/stripe-catalog.sh --live
#                                         # live mode, after `stripe login --project-name geomaster-live`
#
# Creates, per self-serve paid plan: product geomaster_<plan> and two CHF prices (month, year)
# with lookup keys geomaster_<plan>_chf_<month|year>; Stripe converts to the buyer's currency at
# checkout (Adaptive Pricing), so active prices in any other currency are archived.
# Also the early-bird coupon and promotion
# code; and a Customer Portal configuration. Price ids never go into the repo: code finds prices by
# lookup key. Needs the Stripe CLI and jq. Uses no secret from the environment.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PLANS="${PLANS_JSON:-$ROOT/packages/plans/plans.json}"
PROJECT="${STRIPE_PROJECT:-geomaster}"
MODE_FLAG=()
[ "${1:-}" = "--live" ] && MODE_FLAG=(--live)

# The Stripe CLI exits 0 on API errors, so turn an error body into a non-zero exit.
s() {
  local out
  # --live belongs to the subcommand, so it goes last.
  out=$(stripe --project-name "$PROJECT" "$@" ${MODE_FLAG[@]+"${MODE_FLAG[@]}"})
  if jq -e '.error' <<< "$out" >/dev/null 2>&1; then
    jq -r '.error.message' <<< "$out" >&2
    return 1
  fi
  if ! jq -e 'type == "object"' <<< "$out" >/dev/null 2>&1; then
    echo "unexpected Stripe CLI output: ${out:-(empty)}" >&2
    return 1
  fi
  printf '%s\n' "$out"
}

jq -e '.billing' "$PLANS" >/dev/null || { echo "plans.json has no billing block" >&2; exit 1; }
annual=$(jq -r '.billing.annualMonthsCharged' "$PLANS")
account=$(s get /v1/account | jq -r '.id')
echo "Stripe account $account (${MODE_FLAG[*]:-test})"

product_ids=()
for plan in $(jq -r '.plans[] | select(.selfServe and .priceChfMonthly != null and .priceChfMonthly > 0) | .id' "$PLANS"); do
  product="geomaster_$plan"
  name="GEOMASTER $(tr '[:lower:]' '[:upper:]' <<< "${plan:0:1}")${plan:1}"
  if s get "/v1/products/$product" >/dev/null 2>&1; then
    s post "/v1/products/$product" -d name="$name" -d "metadata[plan_id]=$plan" >/dev/null
  else
    s post /v1/products -d id="$product" -d name="$name" -d "metadata[plan_id]=$plan" \
      -d "tax_code=txcd_10103001" >/dev/null
    echo "created product $product"
  fi
  product_ids+=("$product")

  chf=$(jq -r --arg p "$plan" '.plans[] | select(.id == $p) | .priceChfMonthly' "$PLANS")
  for interval in month year; do
    [ "$interval" = month ] && amount=$(( chf * 100 ))
    [ "$interval" = year ] && amount=$(( chf * 100 * annual ))
    key="geomaster_${plan}_chf_${interval}"
    current=$(s get /v1/prices -d "lookup_keys[]=$key" -d active=true | jq -r '.data[0] // empty | "\(.unit_amount) \(.currency) \(.recurring.interval) \(.product)"')
    if [ "$current" = "$amount chf $interval $product" ]; then
      continue
    fi
    s post /v1/prices -d product="$product" -d currency=chf -d unit_amount="$amount" \
      -d "recurring[interval]=$interval" -d tax_behavior=exclusive -d lookup_key="$key" \
      -d transfer_lookup_key=true -d "metadata[plan_id]=$plan" >/dev/null
    echo "price $key = $amount chf/$interval${current:+ (was: $current)}"
  done
done

# Early-bird coupon and promotion code (REQ-10).
coupon=$(jq -r '.billing.earlyBird.couponId' "$PLANS")
if ! s get "/v1/coupons/$coupon" >/dev/null 2>&1; then
  s post /v1/coupons -d id="$coupon" -d name="Early bird" \
    -d percent_off="$(jq -r '.billing.earlyBird.percentOff' "$PLANS")" \
    -d duration=repeating -d duration_in_months="$(jq -r '.billing.earlyBird.durationMonths' "$PLANS")" \
    -d max_redemptions="$(jq -r '.billing.earlyBird.maxRedemptions' "$PLANS")" >/dev/null
  echo "created coupon $coupon"
fi
code=$(jq -r '.billing.earlyBird.promotionCode' "$PLANS")
if [ -z "$(s get /v1/promotion_codes -d code="$code" | jq -r '.data[0].id // empty')" ]; then
  s post /v1/promotion_codes -d "promotion[type]=coupon" -d "promotion[coupon]=$coupon" -d code="$code" >/dev/null
  echo "created promotion code $code"
fi

# Customer Portal (REQ-20): switch plan and interval, update card, invoices, cancel at period end.
portal_args=(
  -d "business_profile[headline]=GEOMASTER subscription"
  -d "features[invoice_history][enabled]=true"
  -d "features[payment_method_update][enabled]=true"
  -d "features[customer_update][enabled]=true"
  -d "features[customer_update][allowed_updates][]=address"
  -d "features[customer_update][allowed_updates][]=tax_id"
  -d "features[customer_update][allowed_updates][]=email"
  -d "features[subscription_cancel][enabled]=true"
  -d "features[subscription_cancel][mode]=at_period_end"
  -d "features[subscription_update][enabled]=true"
  -d "features[subscription_update][default_allowed_updates][]=price"
  -d "features[subscription_update][proration_behavior]=create_prorations"
  # Cheaper plan or yearly to monthly: at period end, as the cancellation policy says.
  -d "features[subscription_update][schedule_at_period_end][conditions][0][type]=decreasing_item_amount"
  -d "features[subscription_update][schedule_at_period_end][conditions][1][type]=shortening_interval"
  -d "metadata[catalog]=geomaster"
)
i=0
for product in "${product_ids[@]}"; do
  prices=$(s get /v1/prices -d product="$product" -d active=true -d currency=chf -d limit=10 | jq -r '.data[].id')
  portal_args+=(-d "features[subscription_update][products][$i][product]=$product")
  for price in $prices; do
    portal_args+=(-d "features[subscription_update][products][$i][prices][]=$price")
  done
  i=$((i + 1))
done
portal=$(s get /v1/billing_portal/configurations -d limit=100 | jq -r '[.data[] | select(.metadata.catalog == "geomaster")][0].id // empty')
if [ -n "$portal" ]; then
  s post "/v1/billing_portal/configurations/$portal" "${portal_args[@]}" >/dev/null
  echo "updated portal configuration $portal"
else
  portal=$(s post /v1/billing_portal/configurations -d default_return_url="https://geo-masterizer.com/en/settings/billing" "${portal_args[@]}" | jq -r '.id')
  echo "created portal configuration $portal"
fi

# Prices in other currencies, left from before CHF-only pricing: archive them now that the portal no longer offers them.
for product in "${product_ids[@]}"; do
  for price in $(s get /v1/prices -d product="$product" -d active=true -d limit=100 | jq -r '.data[] | select(.currency != "chf") | .id'); do
    s post "/v1/prices/$price" -d active=false >/dev/null
    echo "archived price $price"
  done
done

echo "Catalog in sync."
