# Architecture

## Problem: The Dual-Write Problem

When a service must both persist data to a database **and** notify other systems, a naive implementation does two separate writes:

```
BEGIN;
  INSERT INTO orders ...;       ← write 1
COMMIT;
POST /fulfill { ... }          ← write 2 (may fail or be lost)
```

If the process crashes between the two writes, the order exists in the database but the downstream never receives the event. There is no safe way to fix this without distributed transactions (2PC) — which are slow, complex, and still not always safe.

## Solution: Transactional Outbox Pattern

Both writes happen inside **one database transaction**:

```
BEGIN;
  INSERT INTO orders ...;            ← business write
  INSERT INTO txno_outbox ...;       ← outbox write (method call serialized as JSON)
COMMIT;
```

A background worker later reads the outbox and delivers the event. If delivery fails, it retries. If the process crashes before delivery, the entry remains in the outbox and will be retried on restart.

## Component Diagram

```
┌─────────────────────────────────────────────────────────┐
│                        Client                           │
│          POST /orders  { Idempotency-Key: ... }         │
└────────────────────────────┬────────────────────────────┘
                             │ HTTP
                             ▼
┌─────────────────────────────────────────────────────────┐
│                   Order Service (:8081)                  │
│                                                         │
│  ┌─────────────────┐    ┌───────────────────────────┐  │
│  │ OrderController │───▶│ OrderService (@Transact.)  │  │
│  └─────────────────┘    └──────────┬────────────────┘  │
│                                    │  single tx         │
│                         ┌──────────▼────────────────┐  │
│                         │       PostgreSQL           │  │
│                         │  orders                   │  │
│                         │  order_items              │  │
│                         │  idempotency_keys         │  │
│                         │  txno_outbox  ←──────┐    │  │
│                         └──────────────────────│────┘  │
│                                                │        │
│  ┌──────────────────────────────────────────┐  │        │
│  │ OutboxBackgroundProcessor (@Scheduled)   │  │        │
│  │  while (outbox.flush()) { ... }          │──┘        │
│  └──────────────────────┬───────────────────┘          │
└─────────────────────────│───────────────────────────────┘
                          │ HTTP (with retries)
                          ▼
┌─────────────────────────────────────────────────────────┐
│               Fulfillment Service (:8082)                │
│        POST /fulfill  { EventEnvelope }                  │
│        (simulates transient failures)                    │
└─────────────────────────────────────────────────────────┘
```

## Data Flow

1. **Client** sends `POST /orders` with an `Idempotency-Key` header.
2. **OrderController** delegates to **OrderService** which opens a `@Transactional` context.
3. Inside the transaction:
   a. Idempotency check (if key exists, return the existing order)
   b. `INSERT INTO orders` + `INSERT INTO order_items`
   c. `outbox.schedule(FulfillmentPublisher.class).publish(envelope)` — serialises the method call into `txno_outbox`
   d. `INSERT INTO idempotency_keys`
4. Transaction commits → all four rows land atomically.
5. **OutboxBackgroundProcessor** calls `outbox.flush()` every second.
6. The library reads unprocessed rows from `txno_outbox`, calls `FulfillmentPublisher.publish()`.
7. **FulfillmentPublisher** makes an HTTP `POST /fulfill` to the fulfillment service.
8. On success the outbox row is marked `processed = true`. On failure it is retried.
9. After `blockAfterAttempts` failures the row is marked `blocked = true` (dead-lettered).
10. An admin can call `POST /admin/outbox/{id}/unblock` to requeue the entry.

## Retry & DLQ Behaviour

| State | Description |
|-------|-------------|
| `processed=false, blocked=false` | Pending — will be picked up on the next flush |
| `processed=false, blocked=true` | Blocked (DLQ) — requires manual intervention |
| `processed=true, blocked=false` | Done — cleaned up by the library's expiry job |

The `blockAfterAttempts` setting (default: 5) controls when an entry is dead-lettered.
The `attemptFrequency` setting controls the minimum gap between retries.

## Key Design Decisions

See:
- [ADR-0001: Why Outbox over Distributed Transactions](adr/0001-outbox-vs-distributed-tx.md)
- [ADR-0002: API Idempotency Strategy](adr/0002-idempotency-strategy.md)
