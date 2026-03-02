package com.gruelbox.orderservice.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CreateOrderRequest(
    @NotNull UUID orderId,
    @NotBlank String tenantId,
    @NotBlank String currency,
    @NotEmpty @Valid List<ItemRequest> items) {

  public record ItemRequest(
      @NotBlank String sku,
      @Positive int qty,
      @NotNull @Positive BigDecimal unitPrice) {}
}
