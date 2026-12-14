#!/usr/bin/env bash
# Puts the two live Stripe keys in Vercel Production (specs/billing T12, REQ-23, REQ-27).
# The owner runs it and pastes the keys, or lets it read them from a local .env file. They are never
# printed, never written to disk by this script and never passed as command arguments. The secret key
# is checked with Stripe first: live mode, the GEOMASTER catalog, and every permission the site needs.
#
#   scripts/set-stripe-live-keys.sh                 # paste both keys
#   scripts/set-stripe-live-keys.sh --env FILE      # read STRIPE_SECRET_KEY and STRIPE_WEBHOOK_SECRET
#
# Saving the keys turns on real payments, so the script asks first and saves nothing without a "yes".
set -euo pipefail

SCOPE="${VERCEL_SCOPE:-franciscojgonzalezfernandez-4774s-projects}"
PROJECT="${VERCEL_PROJECT:-geomaster}"
SITE="${SITE:-geo-masterizer.com}"
ACCOUNT="acct_1UjlXcDuLAq23ewk"

command -v jq >/dev/null || { echo "jq is missing (brew install jq)." >&2; exit 1; }
vercel whoami >/dev/null 2>&1 || { echo "Run 'vercel login' first." >&2; exit 1; }

value() { # value NAME FILE
  sed -nE "s/^(export )?$1=[\"']?([^\"' ]*).*/\2/p" "$2" | tail -1
}
if [ "${1:-}" = "--env" ]; then
  [ -f "${2:-}" ] || { echo "No such file: ${2:-}" >&2; exit 1; }
  KEY=$(value STRIPE_SECRET_KEY "$2")
  WHSEC=$(value STRIPE_WEBHOOK_SECRET "$2")
  echo "Read both keys from $2 (not shown)."
else
cat <<EOF
1. Restricted key (rk_live_...): https://dashboard.stripe.com/$ACCOUNT/apikeys
   Write: Checkout Sessions, Customer portal. Read: Prices, Coupons, Subscriptions.
2. Webhook signing secret (whsec_...): https://dashboard.stripe.com/$ACCOUNT/workbench/webhooks
   Open the endpoint for $SITE and reveal its signing secret.

Nothing shows while you paste.
EOF
read -rsp "Restricted key: " KEY; echo
read -rsp "Webhook signing secret: " WHSEC; echo
fi
[[ "$KEY" =~ ^(rk|sk)_live_[A-Za-z0-9_]+$ ]] || { echo "STRIPE_SECRET_KEY must start with rk_live_. Nothing was saved." >&2; exit 1; }
[[ "$WHSEC" =~ ^whsec_[A-Za-z0-9+/=_-]+$ ]] || { echo "STRIPE_WEBHOOK_SECRET must start with whsec_. Nothing was saved." >&2; exit 1; }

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

# Ask before saving: once the key is in Vercel, any merge to main deploys it and turns payments on.
echo
echo "This saves both keys in Vercel Production and deploys. Anyone can then pay with a real card."
read -rp "Type 'yes' to accept real payments now: " answer
[ "$answer" = yes ] || { echo "Nothing was saved. Payments stay as they were."; exit 0; }

save() {
  printf '%s' "$2" | vercel env add "$1" --environment production --sensitive --force --yes \
    --project "$PROJECT" --scope "$SCOPE" >/dev/null 2>&1 || { echo "Vercel did not accept $1." >&2; exit 1; }
  echo "Saved $1 in Vercel Production."
}
save STRIPE_WEBHOOK_SECRET "$WHSEC"
save STRIPE_SECRET_KEY "$KEY"
unset KEY WHSEC
vercel redeploy "$SITE" --scope "$SCOPE"

cat <<EOF

Real payments are on. To turn them off:
  vercel env rm STRIPE_SECRET_KEY production --project $PROJECT --scope $SCOPE
  vercel redeploy $SITE --scope $SCOPE
EOF
