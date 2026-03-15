package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.Order;
import com.gruelbox.orderservice.order.OrderRepository;
import com.gruelbox.orderservice.order.OrderStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Generates AI-style insights and summaries from order data
 * (e.g. top tenants, revenue summary, status breakdown).
 */
@Service
@RequiredArgsConstructor
public class OrderInsightsService {

  private final OrderRepository orderRepository;

  public OrderInsightsDto getInsights() {
    List<Order> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 1000));
    long total = recent.size();
    BigDecimal totalRevenue =
        recent.stream()
            .filter(o -> o.getStatus() == OrderStatus.CONFIRMED)
            .map(Order::getTotalAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal avgOrderValue = total > 0 ? totalRevenue.divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    long pending = recent.stream().filter(o -> o.getStatus() == OrderStatus.PENDING).count();
    long confirmed = recent.stream().filter(o -> o.getStatus() == OrderStatus.CONFIRMED).count();
    long cancelled = recent.stream().filter(o -> o.getStatus() == OrderStatus.CANCELLED).count();
    String summary =
        String.format(
            "Across %d orders, total confirmed revenue is %s. Average order value: %s. "
                + "Status breakdown: %d pending, %d confirmed, %d cancelled.",
            total, totalRevenue, avgOrderValue, pending, confirmed, cancelled);
    return new OrderInsightsDto(
        summary,
        totalRevenue,
        avgOrderValue,
        total,
        pending,
        confirmed,
        cancelled);
  }

  public record OrderInsightsDto(
      String summary,
      BigDecimal totalRevenue,
      BigDecimal avgOrderValue,
      long totalOrders,
      long pending,
      long confirmed,
      long cancelled) {}
}
