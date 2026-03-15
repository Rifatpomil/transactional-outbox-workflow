package com.gruelbox.orderservice.ai;

import com.gruelbox.orderservice.order.OrderResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for AI-powered features: recommendations, search, anomalies, predictions, insights. */
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class AiController {

  private final AiRecommendationService recommendationService;
  private final AiSearchService searchService;
  private final AnomalyDetectionService anomalyDetectionService;
  private final DemandPredictionService demandPredictionService;
  private final OrderInsightsService orderInsightsService;

  @GetMapping("/recommendations")
  public List<AiRecommendationService.RecommendationDto> getRecommendations(
      @RequestParam(required = false) String forSku,
      @RequestParam(defaultValue = "10") int limit) {
    return recommendationService.getRecommendations(forSku, limit);
  }

  @GetMapping("/search")
  public List<OrderResponse> search(
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "20") int limit) {
    return searchService.search(q, limit);
  }

  @GetMapping("/anomalies")
  public List<AnomalyDetectionService.AnomalyDto> getAnomalies(
      @RequestParam(defaultValue = "20") int limit) {
    return anomalyDetectionService.detectAnomalies(limit);
  }

  @GetMapping("/demand-prediction")
  public List<DemandPredictionService.DayDemandDto> getDemandPrediction() {
    return demandPredictionService.predictNext7Days();
  }

  @GetMapping("/insights")
  public OrderInsightsService.OrderInsightsDto getInsights() {
    return orderInsightsService.getInsights();
  }
}
