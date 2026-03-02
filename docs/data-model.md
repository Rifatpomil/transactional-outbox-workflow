# Data Model

## Entity Relationship

```
┌──────────────────┐         ┌──────────────────────┐
│      orders      │────────<│     order_items       │
├──────────────────┤         ├──────────────────────┤
│ id (UUID PK)     │         │ id (UUID PK)          │
│ tenant_id        │         │ order_id (FK)         │
│ status           │         │ sku                   │
│ total_amount     │         │ qty                   │
│ currency         │         │ unit_price            │
│ created_at       │         └──────────────────────┘
│ updated_at       │
└────────┬─────────┘
         │ 1:0..1
         ▼
┌──────────────────────────┐
│    idempotency_keys      │
├──────────────────────────┤
│ key (VARCHAR PK)         │
│ request_hash (SHA-256)   │
│ order_id (FK → orders)   │
│ created_at               │
└──────────────────────────┘

┌──────────────────────────┐   ← managed by transactionoutbox library
│       txno_outbox        │
├──────────────────────────┤
│ id (VARCHAR PK)          │
│ uniqueRequestId          │
│ invocation (JSON)        │
│ topic                    │
│ seq                      │
│ lastAttemptTime          │
│ nextAttemptTime          │
│ attempts                 │
│ blocked (BOOL)           │
│ processed (BOOL)         │
│ version                  │
└──────────────────────────┘
```

## Tables

### `orders`

| Column | Type | Notes |
|--------|------|-------|
| `id` | UUID | Client-supplied (part of idempotent design) |
| `tenant_id` | VARCHAR(255) | Multi-tenant discriminator |
| `status` | VARCHAR(20) | `PENDING` / `CONFIRMED` / `CANCELLED` |
| `total_amount` | NUMERIC(19,4) | Computed from items at creation |
| `currency` | VARCHAR(3) | ISO 4217, e.g. `GBP` |
| `created_at` | TIMESTAMPTZ | Set once at insert |
| `updated_at` | TIMESTAMPTZ | Updated on status changes |

**Indexes:** `tenant_id`, `status`, `created_at DESC`

### `order_items`

| Column | Type | Notes |
|--------|------|-------|
| `id` | UUID | Random UUID |
| `order_id` | UUID | FK → `orders.id` (ON DELETE CASCADE) |
| `sku` | VARCHAR(255) | Product identifier |
| `qty` | INT | Must be > 0 |
| `unit_price` | NUMERIC(19,4) | Must be > 0 |

**Indexes:** `order_id`

### `idempotency_keys`

| Column | Type | Notes |
|--------|------|-------|
| `key` | VARCHAR(255) | PK — caller-supplied string (e.g. UUID) |
| `request_hash` | VARCHAR(64) | SHA-256 hex of request JSON — detects payload mismatch |
| `order_id` | UUID | FK → `orders.id` |
| `created_at` | TIMESTAMPTZ | Used for TTL cleanup |

**Indexes:** `order_id`, `created_at DESC`

### `txno_outbox` (library-managed)

Created automatically by `com.gruelbox.transactionoutbox` on first startup. Key columns:

| Column | Type | Notes |
|--------|------|-------|
| `id` | VARCHAR | UUID string PK |
| `invocation` | TEXT | JSON-serialised method name + arguments |
| `blocked` | BOOL | `true` = dead-lettered, needs admin action |
| `processed` | BOOL | `true` = successfully delivered |
| `attempts` | INT | Incremented on each failure |
| `nextAttemptTime` | TIMESTAMPTZ | Not retried before this time |

## Migrations

Managed by [Flyway](https://flywaydb.org/). Files live in `src/main/resources/db/migration/`:

| File | Description |
|------|-------------|
| `V1__create_orders.sql` | `orders` + `order_items` tables and indexes |
| `V2__create_idempotency_keys.sql` | `idempotency_keys` table |

The `txno_outbox` and `txno_version` tables are created automatically by the library's built-in migration manager on startup.
