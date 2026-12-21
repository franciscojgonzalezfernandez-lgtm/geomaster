#!/usr/bin/env bash
# Makes sure every geomaster-core Fly machine is started and /actuator/health answers 200.
# Exits 1 if a machine had to be started (so a scheduled run fails and GitHub notifies the owner)
# or if health never turns green. Needs flyctl and FLY_API_TOKEN (or a local `fly auth login`).
# Used by .github/workflows/deploy-core.yml (after deploy) and core-uptime.yml (every 3 hours).
set -euo pipefail
# flyctl has hung for minutes when Fly is unreachable or the token is bad; the job then timed out as
# "cancelled" (no email). Bound every call so the script fails instead.
fly() { timeout 90 flyctl "$@"; }
APP="${APP:-geomaster-core}"
HEALTH="${HEALTH:-https://geomaster-core.fly.dev/actuator/health}"

stopped=$(fly machine list -a "$APP" --json | jq -r '.[] | select(.state != "started") | "\(.id) \(.state)"')
started_any=0
if [ -n "$stopped" ]; then
  echo "::warning::machines not running: $stopped"
  while read -r id state; do
    fly machine start "$id" -a "$APP"
    started_any=1
  done <<< "$stopped"
fi

for _ in $(seq 1 30); do
  code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "$HEALTH" || true)
  [ "$code" = "200" ] && break
  sleep 5
done
if [ "$code" != "200" ]; then
  echo "::error::$APP health is $code after waiting 150 s"
  exit 1
fi
echo "$APP healthy"
if [ "$started_any" = 1 ]; then
  echo "::error::$APP was stopped and has been started again. If this repeats, check Fly billing (trial orgs stop machines after 5 minutes)."
  exit 1
fi
