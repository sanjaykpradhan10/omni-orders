#!/usr/bin/env bash
# The same events are delivered again, as after a crash before the offset commit.
# The rewards consumer group is rewound, which makes Kafka redeliver.
source "$(dirname "$0")/lib.sh"
clear_chaos

MEMBER=M3
ORDER="RD-$RUN"

forget_enrollments "$MEMBER"

say "Enroll $MEMBER and place one order of 40.00"
enroll "$MEMBER" >/dev/null
BEFORE=$(tracked_spend "$MEMBER")
tiktok_webhook "$ORDER" "$MEMBER" 2
await "order accepted" all_orders_are "$ORDER" OMS_ACCEPTED
await "spend counted" spend_differs_from "$MEMBER" "$BEFORE"
AFTER=$(tracked_spend "$MEMBER")
echo "tracked spend: $BEFORE -> $AFTER"

say "Redeliver: stop rewards-service, rewind its offsets, start it again"
docker compose stop rewards-service >/dev/null 2>&1
docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:29092 \
  --group rewards-service --topic orders.status-changed --reset-offsets --to-earliest --execute >/dev/null
docker compose start rewards-service >/dev/null 2>&1
await "rewards-service is back" curl -fsS "$REWARDS/actuator/health"
await "spend moves again" spend_differs_from "$MEMBER" "$AFTER"
sleep 3

NOW=$(tracked_spend "$MEMBER")
say "Known limitation: no new order, yet tracked spend went $AFTER -> $NOW"
[ "$NOW" != "$AFTER" ]
