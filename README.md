# Payments Platform (local demo)

A small but realistic card payments platform you can run on your laptop. It has 11 Spring Boot
services, Kafka, Postgres, Redis, and a full observability stack (Prometheus, Grafana, Loki,
Tempo, OpenTelemetry). A built-in simulator sends steady traffic, and you can switch on 12
"incident" scenarios to practise finding and fixing production problems.

No real card data is used anywhere. Cards are fake tokens like `tok_4111111111111111`.

## What you need

- Docker with Docker Compose v2 (give Docker at least 8 GB RAM; the full stack uses about 6 GB)
- Java 21 and Maven 3.9+ (only to build the jars; `make up` does this for you)
- `make` and `curl`

## Quick start

```bash
make up            # build all jars + images, start everything (first run takes a few minutes)
make ps            # check everything is "healthy"
make sim-start     # send 20 payments per second (default TPS=20)
open http://localhost:3000   # Grafana, login admin / admin
```

Stop with `make down` (keeps data) or `make clean` (also deletes volumes and data files).

The simulator starts by itself at 5 TPS (`SIM_AUTOSTART_TPS` in `docker-compose.yml`), so the
dashboards have data right away.

## Make commands

| Command | What it does |
|---|---|
| `make build` | Build all jars (skips tests) |
| `make test` | Run unit tests |
| `make it` | Run unit + integration tests (Testcontainers, needs Docker) |
| `make up` | Build and start the whole stack |
| `make infra` | Start only Postgres, Kafka, Redis and the observability tools |
| `make down` / `make clean` | Stop / stop and delete all data |
| `make logs s=payment-service` | Follow logs of one service |
| `make ps` | Show container status |
| `make sim-start TPS=50` / `make sim-stop` / `make sim-status` | Control the traffic simulator |
| `make scenario name=issuer-slow on=true` | Turn an incident scenario on (`on=false` to turn off) |
| `make reset` | Turn every scenario off |

## Architecture

```
 merchant / simulator
        │  X-API-Key
        ▼
  API Gateway :8080 ──► Merchant Service :8081 (API keys, fees)
        │
        ▼
  Payment Service :8082 ──(sync, retry + circuit breaker)──► Authorization Service :8083
   │  idempotency (Redis + DB)                                  │  ├─► Fraud Service :8084 (rules, Redis velocity)
   │  state machine                                             │  └─► Mock Issuer :8085 (balances, holds)
   │  outbox ─► Kafka "payment.events"                          └─► Kafka "auth.events"
   ▼
 Kafka ──► Ledger Service :8086 (double-entry, immutable)
       ──► Notification Service :8089 (webhooks, retries, DLQ)
       ──► Settlement Service :8087 (batches every few minutes, fees, payouts, CSV files)
                    └─► Kafka "settlement.events" ──► Reconciliation Service :8088
                                                     (ours vs ledger vs bank file)
 Payment Simulator :8090 (traffic + scenarios + fake merchant webhook receiver)
```

Every service has its own database (one Postgres server, separate DBs), Flyway migrations,
a Dockerfile, health checks, Prometheus metrics and Swagger UI.

### Payment states

`CREATED → AUTHORIZED → CAPTURED → SETTLED`, with side exits `DECLINED` and `FAILED`
(from CREATED) and `REFUNDED` (from CAPTURED or SETTLED). A payment can be refunded once, for
part or all of the captured amount; a second refund gets 409. Illegal moves are rejected by the
state machine in `PaymentStatus`.

### Response codes

| Code | Meaning | When you see it |
|---|---|---|
| 00 | Approved | normal card |
| 05 | Do not honor | blocked card, or a fraud rule says decline |
| 14 | Invalid card | token fails the Luhn check |
| 51 | Insufficient funds | low-balance card |
| 54 | Expired card | expiry date in the past |
| 59 | Suspected fraud | stolen card list, blocked country, high velocity |
| 91 | Issuer unavailable | issuer down / slow / circuit breaker open |
| 96 | System error | something broke inside our platform |

## Ports and URLs

| What | URL |
|---|---|
| API Gateway (use this for payments) | http://localhost:8080 |
| Grafana (admin / admin) | http://localhost:3000 |
| Prometheus | http://localhost:9090 |
| Postgres (user `payments` / `payments`) | localhost:5433 |
| Kafka (from your host) | localhost:29092 |
| Swagger UI for a service | http://localhost:808X/swagger-ui.html |

Service ports: gateway 8080, merchant 8081, payment 8082, authorization 8083, fraud 8084,
mock-issuer 8085, ledger 8086, settlement 8087, reconciliation 8088, notification 8089,
simulator 8090.

## Demo merchants and cards

| Merchant | API key | Fee |
|---|---|---|
| `mer_coffee` | `sk_test_coffee` | 2.9% |
| `mer_books` | `sk_test_books` | 2.5% |
| `mer_travel` | `sk_test_travel` | 1.5% |

Admin key for `/merchants`: `admin-secret` (header `X-Admin-Key`).

| Card token | Result |
|---|---|
| `tok_4111111111111111` | Approved (big balance) |
| `tok_4200000000000000` | 51 insufficient funds (balance 0.50) |
| `tok_5300000000000006` | 05 blocked card |
| `tok_5400000000000005` (expiry 01/2024) | 54 expired |
| `tok_4000000000000259` | 59 stolen card (fraud) |
| any card with `"country": "KP"` | 59 blocked country |
| `tok_4111111111111112` | 14 invalid (fails Luhn) |

`GET http://localhost:8085/issuer/cards` lists all issuer test cards.

## Try it with curl

```bash
# Create and capture a payment
curl -i -X POST localhost:8080/payments \
  -H 'X-API-Key: sk_test_coffee' -H 'Idempotency-Key: order-1001' -H 'Content-Type: application/json' \
  -d '{"amount":12.50,"currency":"USD","cardToken":"tok_4111111111111111",
       "expiryMonth":12,"expiryYear":2030,"country":"US","capture":true,"description":"latte"}'

# Send the same request again: you get 200 and "Idempotent-Replayed: true", no second charge

curl -s localhost:8080/payments/<id> -H 'X-API-Key: sk_test_coffee'
curl -s localhost:8080/payments/<id>/history -H 'X-API-Key: sk_test_coffee'
curl -s -X POST localhost:8080/refunds/<id> -H 'X-API-Key: sk_test_coffee' \
  -H 'Content-Type: application/json' -d '{"amount":5.00,"reason":"customer request"}'

# Behind the scenes
curl -s localhost:8086/ledger/payments/<id>/entries   # double-entry postings
curl -s localhost:8086/ledger/trial-balance           # debits and credits must always match
curl -s -X POST localhost:8087/settlements/run        # settle now instead of waiting
curl -s localhost:8088/recon/exceptions/summary       # reconciliation problems
```

There is a ready Postman collection in [`postman/`](postman/) with all of these requests.

## Following one payment (traces and logs)

1. Every response has an `X-Request-Id` and an `X-Trace-Id` header. Copy the trace id.
2. In Grafana go to **Explore → Tempo** and paste the trace id. You will see the full path:
   gateway → payment → authorization → fraud → issuer → Kafka → ledger, notification,
   settlement.
3. In **Explore → Loki** search by payment: `{service=~".+"} | paymentId="<id>"`.
   Every JSON log line has `traceId`, `spanId`, `paymentId` and `merchantId`. Click the
   `traceId` field to jump to the trace.
4. In Tempo, the "Logs for this span" button jumps back to Loki.

## Dashboards and alerts

Grafana has five dashboards in the **Payments** folder:

- **Payments Overview**: TPS, approval rate, decline codes, latency, status mix
- **Authorization**: auth latency by step, issuer errors, fraud decisions, circuit breakers, holds
- **Kafka**: consumer lag, DLQ messages, throughput per topic
- **Settlement & Reconciliation**: batches, payouts, recon exceptions by type
- **JVM**: heap, GC, threads, DB connection pool per service

Alerts (Grafana → Alerting): approval rate below 80% for 5 min, p95 auth latency above 1 s,
issuer errors above 5%, consumer lag above 1000, any open recon exception, any DLQ message,
circuit breaker open, JVM heap above 85%, DB pool exhausted. Each alert links to its section in
[`docs/SCENARIOS.md`](docs/SCENARIOS.md).

## Incident scenarios

There are 12 scenarios. Turn one on, watch the dashboards and alerts react, investigate with
traces and logs, then turn it off:

```bash
make scenario name=issuer-slow on=true
make reset
```

The full guide, with what you should see and how to dig in, is in
[`docs/SCENARIOS.md`](docs/SCENARIOS.md).

## Project layout

```
pom.xml                  parent Maven project (Java 21, Spring Boot 3.5)
common-lib/              shared code: events, DTOs, card tokens, feature flags, logging, Kafka DLQ setup
<service>/               one folder per service, each with its own Dockerfile and Flyway migrations
docker-compose.yml       everything you need to run locally
docker/                  config for Postgres, Prometheus, Grafana, Loki, Tempo, Alloy, OTel Collector
scripts/                 generators for the module POMs, Grafana dashboards and alert rules
postman/                 Postman collection
docs/SCENARIOS.md        incident scenario guide
```

Dashboards and alerts are generated: edit `scripts/gen_dashboards.py` or
`scripts/gen_alerts.py` and run them again, instead of editing the JSON/YAML by hand.

## Running tests

```bash
make test   # unit tests (no Docker needed)
make it     # plus integration tests that start real Postgres/Kafka/Redis with Testcontainers
```

## Troubleshooting

- **A service keeps restarting**: `make logs s=<service>`. Most often Postgres or Kafka was not
  ready yet; it will recover on its own after a short while.
- **Docker Hub rate limit while building**: wait a few minutes, or log in with `docker login`.
- **No data in Grafana**: check `make sim-status` and Prometheus targets at
  http://localhost:9090/targets.
- **Everything looks red after a scenario**: run `make reset`, then give it a minute.
