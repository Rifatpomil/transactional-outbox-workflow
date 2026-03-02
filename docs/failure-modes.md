# Failure Modes

This document describes what happens to the system under various failure scenarios and how the transactional outbox pattern handles each one.

## 1. Order Service crashes after DB commit but before HTTP call

**What happens:**
- The order is saved in PostgreSQL.
- The outbox entry is also saved (same transaction).
- No HTTP call has been made to the fulfillment service.

**Recovery:**
When the order service restarts, `OutboxBackgroundProcessor` calls `outbox.flush()`. The outbox entry is still `processed=false` and `blocked=false`, so it is picked up and the fulfillment call is retried. The order is not lost and the event is eventually delivered.

## 2. Fulfillment service is temporarily unavailable (503/timeout)

**What happens:**
- The outbox entry's `attempts` counter is incremented.
- `nextAttemptTime` is set to `now + attemptFrequency`.
- The entry remains in the queue and is retried on the next flush cycle.

**Recovery:**
Automatic. Once the fulfillment service recovers, the next flush will succeed. No data is lost.

## 3. Fulfillment service is permanently unavailable

**What happens:**
- Retries continue until `attempts >= blockAfterAttempts` (default: 5).
- The entry's `blocked` flag is set to `true`.
- `TransactionOutboxListener.blocked()` is called — the order service logs an error alert.
- No further automatic retries occur.

**Recovery:**
An operator must:
1. Identify blocked entries: `GET /admin/outbox/blocked`
2. Investigate the root cause (fix the fulfillment service or re-route the event).
3. Requeue the entry: `POST /admin/outbox/{id}/unblock`

## 4. Order service crashes mid-transaction (before commit)

**What happens:**
- PostgreSQL rolls back the transaction automatically.
- Neither the order row nor the outbox entry is written.

**Recovery:**
None needed. The client receives a network error or timeout and can retry using the same `Idempotency-Key`. The retry creates the order and outbox entry from scratch.

## 5. Duplicate HTTP delivery to fulfillment service

**What happens:**
- The outbox may call the fulfillment service, the fulfillment service processes the event and returns 200, but the order service crashes before marking the outbox entry as `processed=true`.
- On restart, the outbox entry is re-processed and a second HTTP call is made.

**Recovery:**
The fulfillment service **must be idempotent**. It should use the `eventId` field of the `EventEnvelope` to detect and ignore duplicate deliveries. (The demo fulfillment service does not implement this — add an inbox/dedup table in production.)

## 6. Idempotency key collision (same key, different payload)

**What happens:**
- A client submits `POST /orders` with key `K` and payload `P1` — order is created.
- The same client (or a bug) submits `POST /orders` with key `K` and payload `P2`.
- The request hash of `P2` does not match the stored hash for key `K`.

**Result:**
`422 Unprocessable Entity` is returned. The second request is rejected. No duplicate order is created.

## 7. Postgres is unavailable

**What happens:**
- All API calls fail immediately (Spring throws a `DataAccessException`).
- The outbox flush loop fails and logs an error; it retries on the next tick.

**Recovery:**
When Postgres recovers, the order service resumes normally. Pending outbox entries are processed in the next flush cycle.

## Monitoring Checklist

| Metric | What to watch |
|--------|---------------|
| `GET /admin/outbox/summary` | `blockedCount` should be 0 |
| `GET /admin/outbox/pending` | `pendingCount` growing = fulfillment service under load or down |
| Logs | `BLOCKED` log entries trigger an alert |
| Spring Actuator | `/actuator/health` for DB connectivity |
