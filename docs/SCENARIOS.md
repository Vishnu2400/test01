# Incident scenario guide

Each scenario turns on one or more "failure flags" inside the services. The flags are normal
admin endpoints (`POST /admin/flags/{name}?enabled=true` on each service), and the simulator
wraps them so you only need one command.

## How to run a scenario

```bash
make sim-start TPS=20                       # make sure traffic is flowing
make scenario name=<scenario> on=true       # turn it on
#   ... watch Grafana, investigate ...
make scenario name=<scenario> on=false      # turn it off
make reset                                  # or turn every scenario off at once
```

Useful helpers:

```bash
curl -s localhost:8090/sim/scenarios          # list scenarios and which are on
curl -s -X POST localhost:8090/sim/settle-now # run settlement + reconciliation right away
curl -s localhost:8083/admin/flags            # see the flags of one service (any port)
```

Each flag also shows up as the `feature_flag{flag="..."}` metric, so you can see on a graph
exactly when a scenario was turned on.

## A simple way to work an incident

1. **Notice**: which alert fired, which dashboard panel changed, and when.
2. **Scope**: is it all merchants or one? all cards or some? one service or many?
3. **Find an example**: pick one bad payment id (from Grafana, Loki or the API).
4. **Follow it**: open its trace in Tempo; search its logs in Loki with `| paymentId="<id>"`.
5. **Find the cause**: the slow span, the error log, the exception type.
6. **Fix and check**: turn the flag off, then watch the metric go back to normal.
7. **Write it up**: what happened, impact, cause, fix, how to stop it happening again.

## Quick list

| # | Scenario | Flag (service) | Main signal |
|---|---|---|---|
| 1 | `issuer-slow` | `issuer.slow` (mock-issuer) | p95 auth latency, circuit breaker open, code 91 |
| 2 | `issuer-down` | `issuer.down` (mock-issuer) | issuer error rate, approval rate drops |
| 3 | `auth-db-pool` | `auth.db-pool-leak` (authorization) | DB pool pending, FAILED payments |
| 4 | `ledger-consumer-crash` | `ledger.consumer-bug` (ledger) | consumer lag, DLQ messages |
| 5 | `duplicate-payments` | `payment.idempotency-disabled` (payment) | recon DUPLICATE |
| 6 | `settlement-rounding` | `settlement.rounding-bug` (settlement) | recon AMOUNT_MISMATCH |
| 7 | `hold-leak` | `auth.hold-leak` (authorization) | active holds keep rising |
| 8 | `fraud-memory-leak` | `fraud.memory-leak` (fraud) | fraud heap keeps rising |
| 9 | `webhook-down` | `webhook.down` (simulator) | webhook failures, notifications.dlq |
| 10 | `missing-ledger-entry` | `ledger.skip-entries` (ledger) | recon MISSING_LEDGER_ENTRY |
| 11 | `lost-approval` | `auth.lost-approval-record` (authorization) | recon NO_MATCHING_APPROVAL |
| 12 | `phantom-bank-record` | `issuer.phantom-settlement-record` (mock-issuer) | recon MISSING_IN_OURS |

---

## 1. Issuer slow

**What breaks:** the mock issuer waits 3 seconds before answering. The authorization service
has a 2 second read timeout for the issuer, so calls time out and the issuer circuit breaker opens.

**What you will see**
- Alert *p95 authorization latency over 1s*, then *Circuit breaker open*, then *Approval rate
  under 80%*.
- Authorization dashboard: issuer latency jumps, breaker state goes to 1, many `91` declines.
- After the breaker opens, calls fail fast (latency drops again) but approvals stay low.

**How to investigate**
- Tempo: open a slow payment, the `POST /issuer/authorize` span is the long one.
- Loki: `{service="authorization-service"} |= "issuer"` shows timeouts and "circuit open".
- Metric: `resilience4j_circuitbreaker_state{name="issuer",state="open"}`.

**Fix:** turn the flag off. The breaker goes half-open, lets a few calls through, then closes.

## 2. Issuer down

**What breaks:** the issuer returns HTTP 500 to every request.

**What you will see**
- Alert *Issuer error rate over 5%*, then *Approval rate under 80%*.
- Overview: most payments declined with `91`. Latency stays low (fast failures).

**How to investigate**
- Authorization dashboard: "Issuer errors by reason" shows `http_500`.
- Loki: `{service="mock-issuer"} | level="ERROR"`.
- Note the difference from scenario 1: errors, not slowness.

**Fix:** turn the flag off.

## 3. Auth DB pool exhausted

**What breaks:** the authorization service "forgets" to give back a database connection on
some requests. After a short while all 10 connections are taken.

**What you will see**
- Alert *Database connection pool exhausted*, then latency and approval alerts.
- JVM dashboard: `hikaricp_connections_active` for authorization stuck at the max,
  `pending` above 0.
- Payments go to `FAILED` with code `96`, payment-service retries then opens its breaker.

**How to investigate**
- Loki: `{service="authorization-service"} |= "Connection is not available"`.
- Traces show the auth span waiting about 3 s for a connection, with no issuer call at all.
- Ask: "what changed?" — the `feature_flag{flag="auth.db-pool-leak"}` graph shows it.

**Fix:** turn the flag off. Leaked connections are released and the pool recovers in seconds.

## 4. Ledger consumer crash

**What breaks:** the ledger consumer throws on some messages. Each bad message is retried 3
times (2 s apart) and then sent to `payment.events.dlq`. The scenario also sends 3 "poison"
(unreadable) messages. While it retries, the ledger falls behind.

**What you will see**
- Alerts *Kafka consumer lag over 1000* and *Message sent to a dead letter queue*.
- Kafka dashboard: lag for group `ledger-service` climbs; DLQ counter goes up.
- Payments still work for customers — this is a back-office problem.

**How to investigate**
- Loki: `{service="ledger-service"} | level="ERROR"` shows the exception and the offset.
- Read the DLQ:
  `docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic payment.events.dlq --from-beginning --property print.headers=true`
  The headers say why each message failed.
- Ledger trial balance stays at 0 because postings are all-or-nothing.

**Fix:** turn the flag off. Lag drains on its own. DLQ messages need a decision: replay or drop.

## 5. Duplicate payments

**What breaks:** a "bug" turns off the idempotency check, and the simulator retries about 30%
of requests with the same `Idempotency-Key`. Retries now create a second charge.

**What you will see**
- Nothing on the customer dashboards at first. That is the scary part.
- After the next settlement run (`/sim/settle-now`), the *Reconciliation exception found*
  alert fires with type `DUPLICATE`.

**How to investigate**
- `curl -s localhost:8088/recon/exceptions?type=DUPLICATE`
- Query: `psql -h localhost -p 5433 -U payments payment_db -c "select idempotency_key, count(*) from payments group by 1 having count(*) > 1 limit 10;"`
- Logs of the payment service no longer say `Idempotent replay` for retries.

**Fix:** turn the flag off. Refund the duplicates (`POST /refunds/{id}`), then resolve the
exceptions (`POST localhost:8088/recon/exceptions/{id}/resolve`).

## 6. Settlement rounding

**What breaks:** the settlement fee calculation rounds the wrong way on half-cent values.
Our batch now differs from the bank file by a cent here and there.

**What you will see**
- After settlement: recon exceptions of type `AMOUNT_MISMATCH` with tiny differences
  (for example 12.49 vs 12.50).

**How to investigate**
- `curl -s localhost:8088/recon/exceptions?type=AMOUNT_MISMATCH`
- Compare the CSV files in `data/settlement-files/` and `data/issuer-files/` for one batch.
- Look at `FeeCalculator` in settlement-service.

**Fix:** turn the flag off; the next batch is clean.

## 7. Hold leak

**What breaks:** when a payment is declined after the issuer placed a hold, the hold is not
released. Customers see money "stuck" on their card.

**What you will see**
- Authorization dashboard: "Active holds" keeps rising instead of staying flat.
- No alert by default — a good example of a slow, quiet problem.

**How to investigate**
- Metric `auth_open_holds`, or
  `psql -h localhost -p 5433 -U payments authorization_db -c "select status, count(*) from auth_holds group by 1;"`
- The `HoldExpiryJob` releases old holds after their expiry, which hides the problem for a while.

**Fix:** turn the flag off. Existing leaked holds expire on their own.

## 8. Fraud memory leak

**What breaks:** the fraud service keeps 50 KB per check in a list that is never cleared.

**What you will see**
- JVM dashboard: fraud-service heap climbs steadily; GC runs more often.
- After some minutes: alert *JVM heap above 85%*, then slow fraud checks. Authorization fails
  open on fraud errors (allows the payment without a real fraud check and notes it in the
  decision reasons), so approvals stay high and the risk is easy to miss.

**How to investigate**
- Heap graph shape: a ramp that never comes back down after GC = leak.
- Heap dump: `docker compose exec fraud-service jcmd 1 GC.heap_dump /tmp/heap.hprof`.

**Fix:** turn the flag off (the list is cleared), or restart the service.

## 9. Webhook down

**What breaks:** the fake merchant endpoint in the simulator returns HTTP 503.

**What you will see**
- Notification service retries each webhook 3 more times (2 s, 4 s, 8 s), using retry topics.
- After the last try the message goes to `notifications.dlq` and the DLQ alert fires.

**How to investigate**
- `curl -s localhost:8089/notifications/deliveries/summary`
- Loki: `{service="notification-service"} |= "failed on"` shows each failed try and its retry topic.

**Fix:** turn the flag off, then redeliver:
`curl -X POST localhost:8089/notifications/deliveries/<id>/redeliver`.

## 10. Missing ledger entry

**What breaks:** the ledger silently skips about 1 in 5 captures. No errors, no lag.

**What you will see**
- Only reconciliation can catch it: after settlement, `MISSING_LEDGER_ENTRY` exceptions.
- Recon re-checks every 2 minutes, so a late (but real) ledger entry is auto-resolved. These
  ones stay open because the entry never comes.

**How to investigate**
- `curl -s localhost:8086/ledger/payments/<id>/entries` returns no CAPTURE posting.
- Metric `ledger_events_skipped_total` counts the skipped captures (the code logs it only at
  debug level, which is why nobody noticed).

**Fix:** turn the flag off. Past gaps need a correcting posting.

## 11. Lost approval

**What breaks:** for about 1 in 10 payments, authorization approves the payment but does not
save its approval record.

**What you will see**
- After settlement: `NO_MATCHING_APPROVAL` exceptions — we settled money with no approval on
  file. This is a compliance problem, so the authorization team gets involved.

**How to investigate**
- `curl -s localhost:8083/authorizations/<paymentId>` returns 404 although the payment is CAPTURED.
- The trace shows a normal approval; the DB insert span is missing.

**Fix:** turn the flag off.

## 12. Phantom bank record

**What breaks:** the bank's settlement file contains an extra charge we never made.

**What you will see**
- After settlement: one `MISSING_IN_OURS` exception per batch (amount 19.99).

**How to investigate**
- Find the line in `data/issuer-files/` that has no matching payment id in our batch.
- In real life this goes to the bank as a dispute.

**Fix:** turn the flag off.

---

## Reconciliation exceptions

Reconciliation runs after each settlement batch and compares three things: our batch,
the ledger, and the bank file.

| Type | Meaning | Usual cause |
|---|---|---|
| `MISSING_IN_BANK` | we settled it, the bank did not | bank delay, clearing failed |
| `MISSING_IN_OURS` | bank has it, we do not | phantom record, scenario 12 |
| `AMOUNT_MISMATCH` | both have it, amounts differ | fee/rounding bug, scenario 6 |
| `DUPLICATE` | the same charge twice | idempotency broken, scenario 5 |
| `MISSING_LEDGER_ENTRY` | settled but no ledger capture | ledger bug or lag, scenarios 4 and 10 |
| `NO_MATCHING_APPROVAL` | settled but no approval record | scenario 11 |

```bash
curl -s localhost:8088/recon/runs                      # recent runs and counts
curl -s localhost:8088/recon/exceptions/summary        # open exceptions by type
curl -s "localhost:8088/recon/exceptions?status=OPEN"  # details
curl -s -X POST localhost:8088/recon/exceptions/<id>/resolve -H 'Content-Type: application/json' \
  -d '{"note":"refunded duplicate"}'
```

Any open exception fires the *Reconciliation exception found* alert.
