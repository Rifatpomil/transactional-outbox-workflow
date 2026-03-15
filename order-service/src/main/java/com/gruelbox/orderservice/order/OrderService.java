package com.gruelbox.orderservice.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gruelbox.orderservice.fulfillment.EventEnvelope;
import com.gruelbox.orderservice.fulfillment.FulfillmentPublisher;
import com.gruelbox.orderservice.idempotency.IdempotencyKey;
import com.gruelbox.orderservice.idempotency.IdempotencyKeyRepository;
import com.gruelbox.transactionoutbox.TransactionOutbox;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrderService {

  private final OrderRepository orderRepository;
  private final IdempotencyKeyRepository idempotencyKeyRepository;
  private final TransactionOutbox outbox;
  private final ObjectMapper objectMapper;

  /**
   * Creates an order idempotently. All three writes (order, idempotency key, outbox entry) happen
   * inside a single database transaction — the dual-write problem is solved by the outbox pattern.
   *
   * @param idempotencyKeyStr caller-supplied idempotency key (from {@code Idempotency-Key} header)
   * @param request the order payload
   * @return the persisted order (or the previously-created order if the key is a duplicate)
   * @throws IdempotencyConflictException if the same key is submitted with a different payload
   */
  @Transactional
  public Order createOrder(String idempotencyKeyStr, CreateOrderRequest request) {
    String requestHash = hash(request);

    // ── 1. Idempotency check ──────────────────────────────────────────────────
    var existing = idempotencyKeyRepository.findById(idempotencyKeyStr);
    if (existing.isPresent()) {
      IdempotencyKey record = existing.get();
      if (!record.getRequestHash().equals(requestHash)) {
        throw new IdempotencyConflictException(idempotencyKeyStr);
      }
      log.info("Idempotent replay — returning existing order {}", record.getOrderId());
      return orderRepository
          .findById(record.getOrderId())
          .orElseThrow(() -> new NoSuchElementException("Idempotency key exists but order lost"));
    }

    // ── 2. Persist the order ─────────────────────────────────────────────────
    Instant now = Instant.now();
    BigDecimal total =
        request.items().stream()
            .map(i -> i.unitPrice().multiply(BigDecimal.valueOf(i.qty())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);

    Order order =
        Order.builder()
            .id(request.orderId())
            .tenantId(request.tenantId())
            .status(OrderStatus.PENDING)
            .totalAmount(total)
            .currency(request.currency())
            .createdAt(now)
            .updatedAt(now)
            .items(
                request.items().stream()
                    .map(
                        i ->
                            OrderItem.builder()
                                .id(UUID.randomUUID())
                                .orderId(request.orderId())
                                .sku(i.sku())
                                .qty(i.qty())
                                .unitPrice(i.unitPrice())
                                .build())
                    .toList())
            .build();

    Order saved = orderRepository.save(order);

    // ── 3. Schedule the outbox publish (same transaction) ────────────────────
    // The proxy call is recorded in TXNO_OUTBOX — NOT executed immediately.
    // After commit the background worker will call FulfillmentPublisher.publish().
    outbox
        .schedule(FulfillmentPublisher.class)
        .publish(buildEnvelope(saved));

    // ── 4. Record idempotency key (same transaction) ──────────────────────────
    idempotencyKeyRepository.save(
        IdempotencyKey.builder()
            .key(idempotencyKeyStr)
            .requestHash(requestHash)
            .orderId(saved.getId())
            .createdAt(now)
            .build());

    log.info("Order created — id={} tenant={}", saved.getId(), saved.getTenantId());
    return saved;
  }

  public Order getOrder(UUID id) {
    return orderRepository
        .findById(id)
        .orElseThrow(() -> new NoSuchElementException("Order not found: " + id));
  }

  public List<Order> listOrders(String tenantId, int page, int size) {
    var pageable = PageRequest.of(page, size);
    if (tenantId != null && !tenantId.isBlank()) {
      return orderRepository.findByTenantIdOrderByCreatedAtDesc(tenantId.trim(), pageable);
    }
    return orderRepository.findAllByOrderByCreatedAtDesc(pageable);
  }

  public OrderStats getStats() {
    long total = orderRepository.count();
    long pending = orderRepository.countByStatus(OrderStatus.PENDING);
    long confirmed = orderRepository.countByStatus(OrderStatus.CONFIRMED);
    long cancelled = orderRepository.countByStatus(OrderStatus.CANCELLED);
    return new OrderStats(total, pending, confirmed, cancelled);
  }

  // ── Private helpers ───────────────────────────────────────────────────────────

  private EventEnvelope buildEnvelope(Order order) {
    return new EventEnvelope(
        UUID.randomUUID(),
        "ORDER_CREATED",
        "Order",
        order.getId(),
        order.getCreatedAt(),
        order.getTenantId(),
        Map.of(
            "status", order.getStatus().name(),
            "totalAmount", order.getTotalAmount(),
            "currency", order.getCurrency(),
            "items",
                order.getItems().stream()
                    .map(i -> Map.of("sku", i.getSku(), "qty", i.getQty()))
                    .toList()),
        1);
  }

  @SneakyThrows
  private String hash(CreateOrderRequest request) {
    byte[] json = objectMapper.writeValueAsBytes(request);
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(json);
    return HexFormat.of().formatHex(digest);
  }

  // ── Exceptions ────────────────────────────────────────────────────────────────

  public static class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException(String key) {
      super("Idempotency key reused with a different request payload: " + key);
    }
  }
}
