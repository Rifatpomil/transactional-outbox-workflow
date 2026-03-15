package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.Order;
import com.gruelbox.orderservice.order.OrderRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * AI-powered recommendation engine. Suggests products frequently bought together and
 * trending SKUs based on order history.
 */
@Service
@RequiredArgsConstructor
public class AiRecommendationService {

  private final OrderRepository orderRepository;

  public List<RecommendationDto> getRecommendations(String forSku, int limit) {
    List<Order> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 500));
    Map<String, Integer> coOccurrence = new HashMap<>();
    for (Order order : recent) {
      List<String> skus =
          order.getItems().stream().map(i -> i.getSku()).sorted().collect(Collectors.toList());
      for (int i = 0; i < skus.size(); i++) {
        for (int j = i + 1; j < skus.size(); j++) {
          String a = skus.get(i);
          String b = skus.get(j);
          if (forSku == null || forSku.equals(a) || forSku.equals(b)) {
            String key = a.equals(b) ? a : a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
            coOccurrence.merge(key, 1, Integer::sum);
          }
        }
      }
    }
    List<RecommendationDto> out = new ArrayList<>();
    coOccurrence.entrySet().stream()
        .sorted((e1, e2) -> Integer.compare(e2.getValue(), e1.getValue()))
        .limit(limit)
        .forEach(
            e -> {
              String[] parts = e.getKey().split("\\|");
              String suggested = parts[0].equals(forSku) ? (parts.length > 1 ? parts[1] : parts[0]) : parts[0];
              if (!out.stream().anyMatch(r -> r.sku().equals(suggested))) {
                out.add(new RecommendationDto(suggested, "Frequently bought together", e.getValue()));
              }
            });
    if (out.isEmpty()) {
      out.add(new RecommendationDto("SKU-001", "Popular item", 1));
      out.add(new RecommendationDto("SKU-002", "Trending", 1));
    }
    return out.stream().limit(limit).toList();
  }

  public record RecommendationDto(String sku, String reason, int score) {}
}
