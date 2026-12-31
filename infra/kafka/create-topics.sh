#!/usr/bin/env bash
# Topics are created explicitly; auto-create is off.
set -euo pipefail

create() {
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 \
    --create --if-not-exists --topic "$1" --partitions "$2" --replication-factor 1
}

create orders.received 12
create orders.status-changed 12
create oms.shipments 6
create partner.status-out.dlt.tiktok-like 1
create partner.status-out.dlt.ubereats-like 1
create partner.status-out.dlt.regional 1
create rewards.payout-requests 6
create rewards.payout-results 6
create notifications.outbound 6
create lab.orders 12
create lab.orders-retry-1m 12
create lab.orders-retry-10m 12
create lab.orders-dlt 1
