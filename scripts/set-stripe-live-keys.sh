#!/usr/bin/env bash
# Puts the two live Stripe keys in Vercel Production (specs/billing T12, REQ-23, REQ-27).
# The owner runs it and pastes the keys; they are read without echo, never printed, never written to
# disk and never passed as command arguments. The secret key is checked with Stripe first: live mode,
# the GEOMASTER catalog, and every permission the site needs.
#
#   scripts/set-stripe-live-keys.sh            # checks and saves both keys
#
# Real payments start with the next production deployment, so the script asks before starting one.
set -euo pipefail

SCOPE="${VERCEL_SCOPE:-franciscojgonzalezfernandez-4774s-projects}"
PROJECT="${VERCEL_PROJECT:-geomaster}"
SITE="${SITE:-geo-masterizer.com}"
ACCOUNT="acct_1UjlXcDuLAq23ewk"

command -v jq >/dev/null || { echo "jq is missing (brew install jq)." >&2; exit 1; }
vercel whoami >/dev/null 2>&1 || { echo "Run 'vercel login' first." >&2; exit 1; }

cat <<EOF
1. Restricted key (rk_live_...): https://dashboard.stripe.com/$ACCOUNT/apikeys
   Write: Checkout Sessions, Customer portal. Read: Prices, Coupons, Subscriptions.
2. Webhook signing secret (whsec_...): https://dashboard.stripe.com/$ACCOUNT/workbench/webhooks
   Open the endpoint for $SITE and reveal its signing secret.

Nothing shows while you paste.
EOF
read -rsp "Restricted key: " KEY; echo
read -rsp "Webhook signing secret: " WHSEC; echo
[[ "$KEY" =~ ^(rk|sk)_live_[A-Za-z0-9_]+$ ]] || { echo "The first key must start with rk_live_. Nothing was saved." >&2; exit 1; }
[[ "$WHSEC" =~ ^whsec_[A-Za-z0-9+/=_-]+$ ]] || { echo "The second one must start with whsec_. Nothing was saved." >&2; exit 1; }

# The key goes to curl through stdin, so it never shows in the process list.
stripe_api() {
  printf 'header = "Authorization: Bearer %s"\n' "$KEY" | curl -sS -K - "$@"
}
fail=0
needs() { # label, then the curl arguments; an empty POST only tests the permission and creates nothing
  local label=$1 type
  shift
  type=$(stripe_api "$@" | jq -r 'if .error then (.error.code // .error.type) + " " + (.error.message // "") else "ok" end')
  case "$type" in
    *"does not have the required permissions"* | *"Invalid API Key"* | *"Expired API Key"* | *more_permissions_required*)
      echo "  missing: $label"; fail=1 ;;
    *) echo "  ok: $label" ;;
  esac
}
API=https://api.stripe.com/v1
echo "Checking the key with Stripe..."
needs "read Coupons" "$API/coupons?limit=1"
needs "read Subscriptions" "$API/subscriptions?limit=1"
needs "write Checkout Sessions" -X POST "$API/checkout/sessions"
needs "write Customer portal" -X POST "$API/billing_portal/sessions"
price=$(stripe_api "$API/prices?active=true&lookup_keys%5B%5D=geomaster_starter_chf_month" | jq -r '.data[0].livemode // "no"')
if [ "$price" = true ]; then echo "  ok: read Prices, GEOMASTER live catalog"; else echo "  missing: read Prices, or this key belongs to another Stripe account"; fail=1; fi
[ "$fail" = 0 ] || { echo "Nothing was saved. Fix the key in Stripe and run this again." >&2; exit 1; }

save() {
  printf '%s' "$2" | vercel env add "$1" --environment production --sensitive --force --yes \
    --project "$PROJECT" --scope "$SCOPE" >/dev/null 2>&1 || { echo "Vercel did not accept $1." >&2; exit 1; }
  echo "Saved $1 in Vercel Production."
}
save STRIPE_WEBHOOK_SECRET "$WHSEC"
save STRIPE_SECRET_KEY "$KEY"
unset KEY WHSEC

echo
echo "The next production deployment, including any merge to main, turns on REAL payments."
read -rp "Deploy now? Type 'yes' to accept real payments: " answer
if [ "$answer" = yes ]; then
  vercel redeploy "$SITE" --scope "$SCOPE"
else
  echo "Not deployed. To undo: vercel env rm STRIPE_SECRET_KEY production --project $PROJECT --scope $SCOPE"
fi
