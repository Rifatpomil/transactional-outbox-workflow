package com.gruelbox.orderservice.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
    UUID id,
    String tenantId,
    OrderStatus status,
    BigDecimal totalAmount,
    String currency,
    Instant createdAt,
    List<ItemResponse> items) {

  public record ItemResponse(UUID id, String sku, int qty, BigDecimal unitPrice) {}
}
