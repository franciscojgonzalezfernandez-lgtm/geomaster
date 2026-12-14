#!/usr/bin/env bash
# Local payment testing with Stripe test mode (specs/billing T11, REQ-28). Run it next to `pnpm dev`:
#
#   scripts/stripe-dev.sh            # web on localhost:3000
#   PORT=3107 scripts/stripe-dev.sh  # another port
#
# Copies the test key from the root .env into apps/web/.env.local when it is missing there, stores
# the local webhook signing secret next to it, and forwards test events to the web app until you
# stop it. Refuses live keys and never prints a secret. Restart `pnpm dev` after the first run.
# Pay with card 4242 4242 4242 4242, any future date and any CVC.
set -euo pipefail

# In a worktree the gitignored root .env lives in the main checkout.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MAIN="$(cd "$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)/.." && pwd)"
ENV_LOCAL="$ROOT/apps/web/.env.local"
PROJECT="${STRIPE_PROJECT:-geomaster}"

command -v stripe >/dev/null || { echo "Install the Stripe CLI: brew install stripe/stripe-cli/stripe" >&2; exit 1; }

value() { # value NAME FILE
  [ -f "$2" ] || return 0
  sed -nE "s/^(export )?$1=[\"']?([^\"' ]*).*/\2/p" "$2" | tail -1
}
put() { # put NAME VALUE: set it in .env.local, keeping every other line
  local tmp
  tmp=$(mktemp)
  grep -vE "^$1=" "$ENV_LOCAL" > "$tmp" || true
  printf '%s=%s\n' "$1" "$2" >> "$tmp"
  cat "$tmp" > "$ENV_LOCAL"
  rm -f "$tmp"
}

if [ ! -f "$ENV_LOCAL" ]; then
  cp "$ROOT/apps/web/.env.example" "$ENV_LOCAL"
  put BETTER_AUTH_SECRET "$(openssl rand -base64 32)"
  echo "created apps/web/.env.local from .env.example"
fi
chmod 600 "$ENV_LOCAL"

key=$(value STRIPE_SECRET_KEY "$ENV_LOCAL")
if [ -z "$key" ]; then
  key=$(value STRIPE_SECRET_KEY "$ROOT/.env")
  [ -n "$key" ] || key=$(value STRIPE_SECRET_KEY "$MAIN/.env")
fi
case "$key" in
  sk_test_*|rk_test_*) put STRIPE_SECRET_KEY "$key" ;;
  "") echo "No STRIPE_SECRET_KEY in apps/web/.env.local or .env: add your sk_test_ key" >&2; exit 1 ;;
  *) echo "STRIPE_SECRET_KEY is not a test key. Live keys belong only in Vercel production." >&2; exit 1 ;;
esac

put STRIPE_WEBHOOK_SECRET "$(stripe --project-name "$PROJECT" listen --print-secret)"
echo "Test key and webhook secret are in apps/web/.env.local. Restart pnpm dev if it was running."
[ "${1:-}" = "--setup-only" ] && exit 0
# The CLI prints the signing secret when it starts; hide it.
stripe --project-name "$PROJECT" listen --forward-to "localhost:${PORT:-3000}/api/stripe/webhook" 2>&1 \
  | perl -pe 'BEGIN { $| = 1 } s/whsec_\w+/whsec_(hidden)/g'
