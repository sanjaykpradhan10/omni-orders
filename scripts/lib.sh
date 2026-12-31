# Shared helpers for the demo scripts. Start the stack first: docker compose up -d --wait
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

GATEWAY=http://localhost:8081
ORDERS=http://localhost:8082
INVENTORY=http://localhost:8083
REWARDS=http://localhost:8084
LAB=http://localhost:8085
SIM=http://localhost:8090

RUN="$(date +%s)"

say() { printf '\n== %s\n' "$*"; }

json() { curl -fsS -H 'Content-Type: application/json' "$@"; }

# tiktok_webhook <partner order id> <member id> <qty>
tiktok_webhook() {
  local body signature
  body="{\"data\":{\"id\":\"$1\",\"buyer\":{\"member_id\":\"$2\"},\"items\":[{\"sku\":\"LIP-01\",\"qty\":$3,\"unit_price\":20.00}]}}"
  signature=$(printf '%s' "$body" | openssl dgst -sha256 -hmac "${TIKTOK_SECRET:-local-tiktok-secret}" | awk '{print $NF}')
  json -X POST "$GATEWAY/webhooks/tiktok-like" -H "X-Signature: $signature" -d "$body"
}

# await <description> <command that succeeds when done>
await() {
  local description=$1
  shift
  for _ in $(seq 1 60); do
    if "$@" >/dev/null 2>&1; then return 0; fi
    sleep 1
  done
  echo "timed out waiting for: $description" >&2
  return 1
}

# orders <partner order id>
orders() { json "$ORDERS/orders?channelOrderId=$1"; }

all_orders_are() { orders "$1" | jq -e --arg s "$2" 'length > 0 and all(.status == $s)'; }

order_id() { orders "$1" | jq -r '.[0].orderId'; }

enroll() {
  json -X POST "$REWARDS/graphql" -d "{\"query\":\"mutation { enroll(memberId: \\\"$1\\\", offerId: \\\"SPEND100\\\") { enrollmentId status } }\"}"
}

enrollment() {
  json -X POST "$REWARDS/graphql" -d "{\"query\":\"{ enrollment(memberId: \\\"$1\\\", offerId: \\\"SPEND100\\\") { trackedSpend payoutStatus } }\"}"
}

tracked_spend() { enrollment "$1" | jq '.data.enrollment.trackedSpend'; }

spend_differs_from() {
  local now
  now=$(tracked_spend "$1") && [ -n "$now" ] && [ "$now" != "$2" ]
}

# Lets a demo start over for a member who has already been paid.
forget_enrollments() {
  local table
  for table in tracking.reward_tracking catalog.registration assignment.offer_enrollment; do
    psql_in rewards_db "DELETE FROM $table WHERE member_id = '$1'" >/dev/null
  done
}

payout_is() { enrollment "$1" | jq -e --arg s "$2" '.data.enrollment.payoutStatus == $s'; }

partner_heard() {
  json "$SIM/partners/$1/statuses" |
    jq -e --arg o "$2" --arg s "${3:-}" 'any(.[]; .update.orderId == $o and ($s == "" or .update.status == $s))'
}

chaos() { json -X POST "$SIM/chaos" -d "$1" >/dev/null; }

clear_chaos() { curl -fsS -X DELETE "$SIM/chaos"; }

psql_in() { docker compose exec -T postgres psql -U "${POSTGRES_USER:-glow}" -d "$1" -c "$2"; }
