#!/usr/bin/env bash
# The OMS creates the order but answers too late.
source "$(dirname "$0")/lib.sh"
clear_chaos
trap clear_chaos EXIT

ORDER="OT-$RUN"
chaos '{"target":"oms","mode":"COMMIT_THEN_DROP_RESPONSE","delayMs":4000}'

say "One order; every OMS reply arrives after our 2s timeout"
tiktok_webhook "$ORDER" M2 1
await "order-service gives up" all_orders_are "$ORDER" CANCELLED
ID=$(order_id "$ORDER")
sleep 3

say "Our view"
orders "$ORDER" | jq -c '.[] | {orderId, status}'
say "The OMS view: it has these orders, and will ship them"
json "$SIM/oms/orders?clientReference=$ID" | jq -c '.[]'
say "The payment hold"
json "$SIM/payments/holds?orderRef=$ID" | jq -c '.[]'

COUNT=$(json "$SIM/oms/orders?clientReference=$ID" | jq length)
say "Known limitation: $COUNT OMS orders for one customer order, and the order is CANCELLED with its hold released"
[ "$COUNT" -gt 1 ]
