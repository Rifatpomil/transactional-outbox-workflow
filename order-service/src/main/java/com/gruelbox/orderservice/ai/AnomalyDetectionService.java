package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.Order;
import com.gruelbox.orderservice.order.OrderRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Detects anomalous orders (e.g. unusually high value, many line items)
 * for review or fraud prevention.
 */
@Service
@RequiredArgsConstructor
public class AnomalyDetectionService {

  private final OrderRepository orderRepository;

  public List<AnomalyDto> detectAnomalies(int limit) {
    List<Order> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 200));
    if (recent.isEmpty()) {
      return List.of();
    }
    double avgAmount =
        recent.stream()
            .mapToDouble(o -> o.getTotalAmount().doubleValue())
            .average()
            .orElse(0);
    double stdDev =
        Math.sqrt(
            recent.stream()
                .mapToDouble(o -> Math.pow(o.getTotalAmount().doubleValue() - avgAmount, 2))
                .average()
                .orElse(0));
    List<AnomalyDto> anomalies = new ArrayList<>();
    for (Order o : recent) {
      double z = stdDev > 0 ? (o.getTotalAmount().doubleValue() - avgAmount) / stdDev : 0;
      if (z > 2.0) {
        anomalies.add(
            new AnomalyDto(
                o.getId(),
                "HIGH_VALUE",
                "Order amount significantly above average",
                o.getTotalAmount(),
                (float) z));
      }
      if (o.getItems().size() > 10) {
        anomalies.add(
            new AnomalyDto(
                o.getId(),
                "LARGE_BASKET",
                "Unusually high number of line items",
                o.getTotalAmount(),
                1.5f));
      }
    }
    return anomalies.stream().limit(limit).toList();
  }

  public record AnomalyDto(
      UUID orderId, String type, String description, BigDecimal amount, float severity) {}
}
