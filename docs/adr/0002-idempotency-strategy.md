# ADR-0002: API Idempotency Strategy

**Status:** Accepted
**Date:** 2024

## Context

The `POST /orders` endpoint must be safe to retry. Network failures, timeouts, and client bugs can cause a request to be sent more than once. Without idempotency controls, retries would create duplicate orders.

## Options Considered

### Option A: Client-supplied Order ID (PUT semantics)

The client generates the order UUID and uses `PUT /orders/{id}`. Repeated calls with the same ID are no-ops if the order already exists.

**Pros:** Simple, RESTful, no extra header needed

**Cons:**
- Client must generate UUIDs (adds client-side logic)
- Does not detect payload changes (same ID, different payload = ambiguous)

### Option B: `Idempotency-Key` Header (Chosen)

The client supplies an arbitrary string key in an `Idempotency-Key` header. The server stores this key alongside the created order. Repeated calls with the same key and **same payload** return the original response. Calls with the same key but a **different payload** return 422 (Unprocessable Entity).

**Pros:**
- Industry standard (Stripe, PayPal, Adyen all use this pattern)
- Client can use any key (UUID, correlation ID, etc.)
- Detects payload drift via SHA-256 hash comparison
- The key is stored in the same transaction as the order → no race conditions

**Cons:**
- Requires clients to generate and store the key
- Key TTL must eventually be enforced (not implemented in this demo)

### Option C: `PUT /orders/{id}` + `Idempotency-Key` header

Both together.

**Cons:** Redundant — one is sufficient.

## Decision

Use the **`Idempotency-Key` header** approach (Option B).

The implementation stores the key, a SHA-256 hash of the request body, and the resulting order ID in the `idempotency_keys` table — **inside the same database transaction** as the order creation and outbox write. This makes the entire operation atomic: there is no window where the key could be stored but the order not created, or vice versa.

## Consequences

- Clients **must** supply a unique `Idempotency-Key` on every `POST /orders` request.
- A missing header returns 400 Bad Request.
- A key reused with a different payload returns 422 Unprocessable Entity.
- Keys are not currently expired — a TTL cleanup job should be added for production use.
