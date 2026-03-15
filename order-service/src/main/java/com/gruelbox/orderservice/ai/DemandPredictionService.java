package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.Order;
import com.gruelbox.orderservice.order.OrderRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Predicts order demand for the next 7 days based on recent history
 * using a simple trend model.
 */
@Service
@RequiredArgsConstructor
public class DemandPredictionService {

  private final OrderRepository orderRepository;

  public List<DayDemandDto> predictNext7Days() {
    Instant weekAgo = Instant.now().minus(7, ChronoUnit.DAYS);
    List<Order> recent = orderRepository.findSince(weekAgo, PageRequest.of(0, 2000));
    Map<LocalDate, Long> countsByDay =
        recent.stream()
            .collect(
                Collectors.groupingBy(
                    o -> o.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                    Collectors.counting()));
    int[] recentCounts = new int[7];
    Instant now = Instant.now();
    for (int i = 0; i < 7; i++) {
      LocalDate day = now.atZone(ZoneOffset.UTC).toLocalDate().minusDays(6 - i);
      recentCounts[i] = countsByDay.getOrDefault(day, 0L).intValue();
    }
    double trend = 0;
    for (int i = 1; i < 7; i++) {
      trend += (recentCounts[i] - recentCounts[i - 1]) / 6.0;
    }
    double base = recentCounts[6] + trend;
    List<DayDemandDto> out = new ArrayList<>();
    for (int d = 1; d <= 7; d++) {
      double predicted = Math.max(0, base + trend * d);
      LocalDate future = now.atZone(ZoneOffset.UTC).toLocalDate().plusDays(d);
      out.add(
          new DayDemandDto(
              future.toString(),
              (int) Math.round(predicted),
              (int) Math.round(predicted * 0.9),
              (int) Math.round(predicted * 1.1)));
    }
    return out;
  }

  public record DayDemandDto(String date, int predictedOrders, int lowBound, int highBound) {}
}
