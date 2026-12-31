# omni-orders

A small omnichannel order system built with Java 21, Spring Boot 4, PostgreSQL, Kafka and Docker Compose.

Partner marketplaces send orders in.
The system reserves stock, holds payment, submits the order to an order management system (OMS), captures the payment on shipment and reports status back to the partner.
A "Spend and Get" promotion tracks member spend and pays a store credit.

Payment, OMS, partners, member directories and payouts are simulated, so the whole system runs on one machine.

## Architecture

```mermaid
flowchart LR
    P[Partners] -->|webhooks| G[partner-gateway]
    G -->|orders.received| O[order-service]
    O --> I[inventory-service]
    O --> S[simulators: payment, OMS]
    S -->|oms.shipments| O
    O -->|orders.status-changed| G
    O -->|orders.status-changed| R[rewards-service]
    G --> P
```

`lag-lab` is a separate app for experimenting with Kafka consumer lag.

## Running it

You need Docker, plus `curl`, `jq` and `openssl` for the scripts.
Java 21 is needed only to build and test outside Docker.

```bash
docker compose up -d --wait   # build and start everything
scripts/e2e.sh                # one order, from partner webhook to payout
docker compose down           # stop (add -v to wipe the data)
```

Tests use Testcontainers, so they need Docker too:

```bash
./mvnw verify
```

## Known limitations

This is an early version that handles the happy path.
Each of these scripts reproduces a weakness under failure or load:

| Script | What goes wrong |
|---|---|
| `scripts/oms-timeout.sh` | A slow OMS leads to duplicate OMS orders and a released payment hold |
| `scripts/redelivery.sh` | Redelivered Kafka events are counted twice |
| `scripts/oversell.sh` | Concurrent buyers oversell the last units |
| `scripts/slow-partner.sh` | One slow partner delays status updates to the others |
| `scripts/rewards-enrollment.sh` | Long-standing members cannot enroll, and repeat enrollment creates duplicates |
| `scripts/consumer-lag.sh` | A hot partition, or a bad message, builds up consumer lag |

## License

[MIT](LICENSE)
