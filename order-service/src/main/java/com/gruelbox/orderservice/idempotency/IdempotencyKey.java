package com.gruelbox.orderservice.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "idempotency_keys")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IdempotencyKey {

  /** The caller-supplied idempotency key (e.g. UUID string from the Idempotency-Key header). */
  @Id
  @Column(nullable = false)
  private String key;

  /** SHA-256 hash of the request body — used to detect same-key/different-payload conflicts. */
  @Column(name = "request_hash", nullable = false)
  private String requestHash;

  /** The order that was created for this idempotency key. */
  @Column(name = "order_id", nullable = false)
  private UUID orderId;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;
}
