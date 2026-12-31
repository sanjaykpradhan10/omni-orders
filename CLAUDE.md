# omni-orders

An omnichannel order system.
Partner marketplaces send orders in, the system reserves stock, holds payment, submits to an order management system (OMS), captures on shipment and reports status back.
A "Spend and Get" promotion tracks member spend and pays a store credit.

Java 21, Spring Boot 4, Maven multi-module, PostgreSQL, Kafka, Docker Compose.

## Layout

| Path | Port | Purpose |
|---|---|---|
| `apps/partner-gateway` | 8081 | Partner webhooks in, status updates out |
| `apps/order-service` | 8082 | Order flow: reserve, hold, OMS, capture |
| `apps/inventory-service` | 8083 | Stock and reservations |
| `apps/rewards-service` | 8084 | Spend and Get: GraphQL enrollment, spend tracking, payout |
| `apps/lag-lab` | 8085 | Kafka consumer lag experiments |
| `apps/simulators` | 8090 | Fake payment, OMS, partners, member directories, payouts, notifications |
| `libs/events` | | Event envelope, canonical order model, topic names |
| `libs/testkit` | | Test helpers: stub HTTP server, Kafka probe |
| `infra` | | Database and Kafka topic setup |
| `scripts` | | End-to-end demo and failure scenarios |

The Temporal dev server runs in compose (7233, UI 8233), but no app uses it yet.

## Commands

```bash
./mvnw verify                  # build and test, needs Docker
docker compose up -d --wait    # build and start the whole stack
docker compose down            # stop, keeping data (add -v to wipe it)
scripts/e2e.sh                 # happy path, from partner webhook to payout
scripts/oversell.sh            # a failure scenario; see also oms-timeout, redelivery,
                               # slow-partner, rewards-enrollment and consumer-lag
```

To debug one app from an IDE, run `docker compose stop <app>` and start it on the host; `application.yml` defaults to `localhost`.

## Conventions

- Package root is `com.glow.<app>`.
- Each app owns its database. Apps share code through `libs/`, never tables.
- Schema changes go through Flyway migrations.
- Kafka topics are created in `infra/kafka/create-topics.sh`; auto-create is off.
- Use explicit SQL with `JdbcClient`.
- Tests use Testcontainers with real Postgres and Kafka, not H2.
- Versions not managed by the Spring Boot parent are pinned in the root `pom.xml`.
- No secrets in git. Local defaults can be overridden in `.env` (see `.env.example`).

## Simulating failures

`POST /chaos` on the simulators switches on delays, errors, rejections and dropped responses; `DELETE /chaos` clears them.
The simulators keep their state in memory.
