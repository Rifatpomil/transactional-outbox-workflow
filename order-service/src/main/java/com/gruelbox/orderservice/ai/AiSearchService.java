package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.Order;
import com.gruelbox.orderservice.order.OrderRepository;
import com.gruelbox.orderservice.order.OrderResponse;
import com.gruelbox.orderservice.order.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Smart search over orders with natural-language-style keyword matching
 * (e.g. by SKU, tenant, currency, status).
 */
@Service
@RequiredArgsConstructor
public class AiSearchService {

  private final OrderRepository orderRepository;

  public List<OrderResponse> search(String query, int limit) {
    if (query == null || query.isBlank()) {
      return orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, limit)).stream()
          .map(this::toResponse)
          .toList();
    }
    String q = query.trim().toLowerCase();
    Stream<Order> all =
        orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 500)).stream();
    return all
        .filter(
            o ->
                o.getTenantId().toLowerCase().contains(q)
                    || o.getCurrency().toLowerCase().contains(q)
                    || o.getStatus().name().toLowerCase().contains(q)
                    || o.getItems().stream().anyMatch(i -> i.getSku().toLowerCase().contains(q)))
        .limit(limit)
        .map(this::toResponse)
        .toList();
  }

  private OrderResponse toResponse(Order o) {
    return new OrderResponse(
        o.getId(),
        o.getTenantId(),
        o.getStatus(),
        o.getTotalAmount(),
        o.getCurrency(),
        o.getCreatedAt(),
        o.getItems().stream()
            .map(
                i ->
                    new OrderResponse.ItemResponse(
                        i.getId(), i.getSku(), i.getQty(), i.getUnitPrice()))
            .toList());
  }
}
