# ADR-0001: Transactional Outbox over Distributed Transactions

**Status:** Accepted
**Date:** 2024

## Context

The order service must guarantee that when an order is persisted to PostgreSQL, a corresponding event is delivered to the fulfillment service. We need to decide how to coordinate the two writes reliably.

## Options Considered

### Option A: Two-Phase Commit (2PC / XA)

Write to the database and publish to the message broker/HTTP as a single distributed transaction coordinated by a transaction manager.

**Pros:**
- Atomic from the caller's perspective
- No risk of partial failure

**Cons:**
- Requires XA-capable databases and brokers (most cloud services don't support it)
- Significant performance overhead (prepare + commit rounds)
- Complex failure recovery — coordinator crashes leave participants in doubt
- Effectively deprecated in the modern cloud-native world

### Option B: Outbox Pattern (Chosen)

Write both the business data and the "intent to publish" inside a **single local database transaction**. A background worker reads the outbox and delivers the event asynchronously.

**Pros:**
- Leverages standard ACID transactions — no special infrastructure
- Works with any database and any messaging system
- Well-understood failure modes (see [failure-modes.md](../failure-modes.md))
- Library (`com.gruelbox:transactionoutbox`) handles retry, back-off, DLQ, and ordering

**Cons:**
- Eventual consistency — the event may arrive seconds after the order is committed
- Requires idempotent consumers (downstream must handle duplicate delivery)
- Adds operational complexity (monitoring the outbox backlog)

## Decision

Use the **Transactional Outbox Pattern** via `com.gruelbox:transactionoutbox-spring`.

The trade-off of eventual consistency is acceptable because:
1. Order creation and fulfillment triggering do not need to be synchronous from the user's perspective.
2. The retry mechanism ensures at-least-once delivery with observable failure behaviour.
3. 2PC is not a realistic option for cloud-native PostgreSQL deployments.

## Consequences

- Consumers of the `ORDER_CREATED` event must be idempotent.
- The outbox backlog must be monitored (see `/admin/outbox/summary`).
- Blocked entries must be resolved by an operator via `/admin/outbox/{id}/unblock`.
