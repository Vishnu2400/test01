# Scenario cases (for building stories)

Real-life problems that happen in payment systems like this one. Each case is written so you can
turn it into a story: **what happened → how it was noticed → how it was investigated → the
cause → the fix → what was done so it doesn't happen again**.

The "Practice with" line tells you which simulator scenario (see `docs/SCENARIOS.md`) lets you
see something similar on this platform.

---

## Ledger and Kafka

### Case 1: Ledger fails on some payment events (the one we worked through)
- **What happened:** the ledger stopped recording about 1 in 5 payments. Customers were not
  affected (their payments went through), but the money records fell behind.
- **How it was noticed:** the Kafka dashboard showed consumer lag for `ledger-service` climbing
  (to about 24K), and the dead letter queue `payment.events.dlq` count going up.
- **Investigation:**
  1. Lag and DLQ on the dashboard both pointed to one consumer: the ledger.
  2. Filtered the ledger logs for `ERROR` (the `INFO` lines are normal activity and hide the
     problem). Found "Sending message from payment.events offset 26037 to payment.events.dlq".
  3. The error named the method that failed: `LedgerEventsListener.onPaymentEvent`.
  4. Noticed other payments (like a 3.36 USD one) were booked fine, so it failed only for some
     payments, not all.
  5. Read the method and found an `if` block throwing "Cannot parse amount" on valid amounts.
- **Cause:** a code bug in the ledger listener.
- **Fix:** removed the bad code, deployed the ledger, watched the lag drain, then replayed the DLQ
  messages so the missing entries got recorded. Threw away 3 truly broken ("poison") messages.
- **Prevention:** a unit test for the failing case; an alert on any DLQ message.
- **Practice with:** `ledger-consumer-crash`

### Case 2: Bad data in a message
- **What happened:** a message arrived with a missing field (no currency) or an odd amount format
  (`"12,50"` instead of `12.50`). The ledger could not read it.
- **How it was noticed:** DLQ alert; a handful of messages, not a flood.
- **Investigation:** read the message itself from the DLQ (with its headers, which hold the error),
  then traced which service produced it and from which request.
- **Cause:** the sending service didn't validate its input, or a manual data fix wrote bad data.
- **Fix:** fixed the data and replayed; added validation on the sender side.
- **Prevention:** a shared message schema, with validation before publishing.
- **Practice with:** the 3 poison messages in `ledger-consumer-crash`

### Case 3: Message format changed (version mismatch)
- **What happened:** the payment team renamed a field (`amount` → `eventAmount`) and deployed.
  The ledger was still on the old version and started failing on every new message.
- **How it was noticed:** lag climbed sharply right after a deployment, and the DLQ filled fast.
- **Investigation:** lined up the deploy time against the first error in the logs. "What changed?"
  is the first question to ask.
- **Cause:** a breaking change in a shared event, with no coordination between teams.
- **Fix:** rolled back the payment service, then released the change in two steps: send both field
  names → update every consumer → remove the old name.
- **Prevention:** contract tests between producer and consumer; backward-compatible changes only.

### Case 4: Ledger database slow or down
- **What happened:** the ledger's database ran out of disk space (or was being maintained), so
  writes failed or took seconds.
- **How it was noticed:** lag grew steadily, with few or no DLQ messages, because the ledger kept
  retrying. The JVM dashboard showed the DB connection pool full.
- **Investigation:** logs showed connection timeouts; the database's own metrics showed disk full or
  slow queries.
- **Cause:** infrastructure, not code.
- **Fix:** freed disk space or scaled the database; the ledger caught up on its own once the database
  recovered. No replay was needed.
- **Prevention:** disk and slow-query alerts on the database; capacity planning.
- **Practice with:** `auth-db-pool` (same signals, in another service)

### Case 5: Duplicate or out-of-order events
- **What happened:** Kafka delivered the same event twice (after a restart), or a refund arrived
  before its capture.
- **How it was noticed:** the trial balance was off, or a payment showed two capture entries.
- **Investigation:** looked at the ledger entries for that payment id, and the event ids received.
- **Cause:** the consumer wasn't idempotent, or assumed events arrive in order.
- **Fix:** store processed event ids and skip repeats (this platform does that in `processed_events`);
  park events that arrive too early and retry them later.
- **Prevention:** design every consumer to be safe to run twice.

### Case 6: Ledger silently skipping entries
- **What happened:** no errors, no lag, but some captures were never recorded.
- **How it was noticed:** only by reconciliation: `MISSING_LEDGER_ENTRY` exceptions after settlement.
- **Investigation:** for one missing payment, checked the ledger logs and found the event was received
  but "not booked" at debug level, which nobody reads.
- **Cause:** a code path that returned early without an error.
- **Fix:** fixed the code and posted correcting entries for the gaps.
- **Prevention:** never swallow a failure quietly; count skips in a metric and alert on it.
- **Practice with:** `missing-ledger-entry`

---

## Authorization and the bank (issuer)

### Case 7: The bank becomes slow
- **What happened:** the issuing bank took 3+ seconds to answer instead of 200 ms.
- **How it was noticed:** p95 authorization latency alert, then approval rate dropped below 80%.
- **Investigation:** a trace of one slow payment showed the time was all in the bank call. The
  circuit breaker opened to protect the platform, which turned slow calls into fast `91` declines.
- **Cause:** the bank's problem, not ours.
- **Fix:** contacted the bank; the breaker kept our system healthy meanwhile.
- **Prevention:** timeouts plus a circuit breaker on every outside call; a status page for partners.
- **Practice with:** `issuer-slow`

### Case 8: The bank is down
- **What happened:** the bank returned errors for every request.
- **How it was noticed:** issuer error rate alert; most payments declined with code `91`, but latency
  stayed low (fast failures, unlike case 7).
- **Fix:** switched traffic to a backup route if one existed; otherwise told merchants and waited.
- **Story tip:** a good one for explaining how to tell "slow" apart from "down".
- **Practice with:** `issuer-down`

### Case 9: Database connection leak
- **What happened:** after a release, the authorization service slowly used up all its database
  connections, then every request failed.
- **How it was noticed:** DB pool exhausted alert; `FAILED` payments with code `96`.
- **Investigation:** the pool graph showed "active" stuck at the max and "pending" rising. The release
  time matched. Found a code path that opened a connection and never closed it.
- **Fix:** rolled back, then fixed the code with try-with-resources.
- **Prevention:** a leak-detection setting in the connection pool; load tests before release.
- **Practice with:** `auth-db-pool`

### Case 10: Money stuck on customers' cards (hold leak)
- **What happened:** declined payments left a hold on the card, so customers saw less available
  money and complained to their bank.
- **How it was noticed:** customer complaints first; then the "active holds" graph kept rising
  instead of staying flat.
- **Cause:** the decline path forgot to release the hold.
- **Fix:** fixed the code; released the stuck holds with a one-off job.
- **Prevention:** an alert on hold count growth; an expiry job as a safety net.
- **Practice with:** `hold-leak`

### Case 11: Fraud service memory leak
- **What happened:** the fraud service kept data in memory and never cleared it; after hours it
  slowed down and crashed.
- **How it was noticed:** the heap graph rose like a ramp and never came back down after GC.
- **Investigation:** took a heap dump and found one big list holding millions of objects.
- **Fix:** restarted (short term), then fixed the code to clear the list (real fix).
- **Story tip:** shows the difference between a quick workaround and the real fix.
- **Practice with:** `fraud-memory-leak`

---

## Payments, settlement and reconciliation

### Case 12: Customer charged twice
- **What happened:** a mobile app retried on a timeout, and the customer was charged twice.
- **How it was noticed:** a customer complaint, then reconciliation flagged `DUPLICATE`.
- **Investigation:** found two payments with the same idempotency key; the idempotency check had been
  turned off by a config change.
- **Fix:** restored the check, refunded the duplicates, and resolved the recon exceptions.
- **Prevention:** a unique database constraint on (merchant, idempotency key) as a final guard.
- **Practice with:** `duplicate-payments`

### Case 13: Payout off by one cent
- **What happened:** merchant payouts differed from the bank's numbers by a cent here and there.
- **How it was noticed:** reconciliation flagged `AMOUNT_MISMATCH` with tiny differences.
- **Cause:** fees rounded the wrong way on half-cent values.
- **Fix:** fixed the rounding (always use `BigDecimal` with an agreed rounding mode, never `double`).
- **Story tip:** small amounts × millions of payments = real money.
- **Practice with:** `settlement-rounding`

### Case 14: Charge in the bank file we never made
- **What happened:** the bank's settlement file contained a charge with no matching payment on our side.
- **How it was noticed:** reconciliation flagged `MISSING_IN_OURS`.
- **Fix:** raised a dispute with the bank, with evidence.
- **Practice with:** `phantom-bank-record`

### Case 15: Approved payment with no approval record
- **What happened:** a payment was approved and settled, but the approval was never saved.
- **How it was noticed:** reconciliation flagged `NO_MATCHING_APPROVAL`; a compliance concern.
- **Cause:** the save step failed after the approval was sent back, with no error raised.
- **Fix:** saved the record in the same transaction as the decision.
- **Practice with:** `lost-approval`

---

## Notifications

### Case 16: Merchant's webhook endpoint is down
- **What happened:** a merchant's server was down, so they stopped getting "payment approved" messages.
- **How it was noticed:** webhook failure count rose; messages reached `notifications.dlq` after retries.
- **Fix:** told the merchant; once they recovered, redelivered the failed webhooks.
- **Prevention:** retries with growing waits; a dashboard merchants can use to see failed webhooks.
- **Practice with:** `webhook-down`

---

## Tips for turning a case into a story

- **Start with the impact**, in numbers: "about 20% of payments weren't recorded in the ledger",
  "lag reached 24,000 messages".
- **Say how you noticed:** an alert, a dashboard, a customer complaint, or reconciliation.
- **Show your steps:** metrics → logs (filter for `ERROR`) → trace → code. Mention the dead ends.
- **Name the cause clearly:** code bug, bad data, a change by another team, or infrastructure.
- **Separate the quick fix from the real fix:** restart or rollback vs. code change.
- **End with prevention:** a test, an alert, a design change, or a team process.
- **Keep it honest:** say what you did yourself, versus what the team did.
