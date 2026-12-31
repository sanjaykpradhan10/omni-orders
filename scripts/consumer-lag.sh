#!/usr/bin/env bash
# A hot partition behind a slow consumer. Add "poison" to see a stuck partition instead.
source "$(dirname "$0")/lib.sh"

POISON=0
if [ "${1:-}" = poison ]; then POISON=100; fi

say "2000 messages, 90% from one partner, 100 ms of work each"
json -X POST "$LAB/lab/produce" -d "{\"count\":2000,\"hotPartnerShare\":0.9,\"poisonEveryN\":$POISON}"
sleep 10

say "Lag per partition after 10 seconds"
docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:29092 --describe --group lab \
  | awk 'NR<=2 || /lab.orders/' | awk '{print $2, $3, $4, $5, $6}' | column -t
json "$LAB/lab/stats"; echo
say "Known limitation: one partition holds most of the lag (with poison: its committed offset stops moving)"
