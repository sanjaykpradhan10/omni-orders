#!/usr/bin/env bash
# Four buyers, three units.
source "$(dirname "$0")/lib.sh"

SKU="OS-$RUN"
json -X PUT "$INVENTORY/inventory/$SKU" -d '{"available":3}'

say "Four reservations at once for $SKU, which has 3 units"
for buyer in 1 2 3 4; do
  curl -s -o /dev/null -w "buyer $buyer: HTTP %{http_code}\n" -H 'Content-Type: application/json' \
    -X POST "$INVENTORY/reservations" -d "{\"orderId\":\"$SKU-$buyer\",\"sku\":\"$SKU\",\"qty\":1}" &
done
wait

psql_in inventory_db "SELECT (SELECT available FROM inventory WHERE sku = '$SKU') AS available,
                             count(*) AS reserved FROM reservation WHERE sku = '$SKU'"
COUNT=$(docker compose exec -T postgres psql -U "${POSTGRES_USER:-glow}" -d inventory_db -Atc "SELECT count(*) FROM reservation WHERE sku = '$SKU'")
say "Known limitation: $COUNT reservations for 3 units"
[ "$COUNT" -gt 3 ]
