#!/usr/bin/env bash
# Happy path: enroll, partner webhook, order, shipment, status back, spend, payout.
source "$(dirname "$0")/lib.sh"
clear_chaos

ORDER="TT-$RUN"
MEMBER=M1

forget_enrollments "$MEMBER"

say "Enroll $MEMBER in Spend and Get"
enroll "$MEMBER"; echo
BEFORE=$(tracked_spend "$MEMBER")

say "Signed webhook from the TikTok-like partner: $ORDER (6 x 20.00)"
tiktok_webhook "$ORDER" "$MEMBER" 6
await "OMS accepts the order" all_orders_are "$ORDER" OMS_ACCEPTED
orders "$ORDER" | jq -c '.[]'
ID=$(order_id "$ORDER")
OMS_ID=$(orders "$ORDER" | jq -r '.[0].omsOrderId')

say "Warehouse ships it"
json -X POST "$SIM/oms/orders/$OMS_ID/ship"
await "order is SHIPPED" all_orders_are "$ORDER" SHIPPED
json "$SIM/payments/holds?orderRef=$ID" | jq -c '.[]'

say "Statuses the partner received"
await "partner hears IN_TRANSIT" partner_heard tiktok-like "$ORDER" IN_TRANSIT
json "$SIM/partners/tiktok-like/statuses" | jq -c --arg o "$ORDER" '.[] | select(.update.orderId == $o) | .update'

say "Spend, payout run, payout result"
await "spend is tracked" spend_differs_from "$MEMBER" "$BEFORE"
curl -fsS -X POST "$REWARDS/payouts/run?asOf=2027-04-15"
await "payout is PAID" payout_is "$MEMBER" PAID
enrollment "$MEMBER"; echo

say "Emails sent to $MEMBER"
json "$SIM/notifications" | jq -r --arg m "$MEMBER" '.[] | select(.memberId == $m) | .template' | sort | uniq -c

say "DONE: the whole path works"
