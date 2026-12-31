#!/usr/bin/env bash
# One slow partner delays the status updates of the others.
source "$(dirname "$0")/lib.sh"
clear_chaos
trap clear_chaos EXIT

chaos '{"target":"partner:tiktok-like","mode":"SLOW","delayMs":8000}'

say "Three orders from the slow TikTok-like partner, then one from the regional one"
for i in 1 2 3; do tiktok_webhook "SP-TT-$i-$RUN" M2 1; done
for i in 1 2 3; do await "slow order $i accepted" all_orders_are "SP-TT-$i-$RUN" OMS_ACCEPTED; done
RG="SP-RG-$RUN"
START=$(date +%s)
json -X POST "$GATEWAY/webhooks/regional" -H "X-Api-Key: ${REGIONAL_API_KEY:-local-regional-key}" \
  -d "{\"ref\":\"$RG\",\"customer\":\"M2\",\"product\":\"MAS-01\",\"count\":1,\"amount\":18.00}"
await "regional partner hears back" partner_heard regional "$RG"
TOOK=$(($(date +%s) - START))

say "Known limitation: the healthy partner waited ${TOOK}s behind the slow one"
[ "$TOOK" -ge 5 ]
