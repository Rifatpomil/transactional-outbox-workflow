package com.gruelbox.orderservice.fulfillment;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Called <em>through</em> the TransactionOutbox proxy — never invoked directly from application
 * code. The outbox serialises the method arguments to its table and executes this method
 * asynchronously after the originating transaction commits.
 *
 * <p>If the downstream call fails, the outbox retries with back-off until the entry is either
 * processed or blocked (dead-lettered).
 */
@Service
@Slf4j
public class FulfillmentPublisher {

  private final RestClient restClient;

  public FulfillmentPublisher(
      @Value("${fulfillment.service.url:http://localhost:8082}") String fulfillmentServiceUrl) {
    this.restClient = RestClient.builder().baseUrl(fulfillmentServiceUrl).build();
  }

  public void publish(EventEnvelope envelope) {
    log.info(
        "Publishing event — type={} aggregateId={} eventId={}",
        envelope.eventType(),
        envelope.aggregateId(),
        envelope.eventId());

    restClient
        .post()
        .uri("/fulfill")
        .body(envelope)
        .retrieve()
        .toBodilessEntity(); // throws on 4xx/5xx, triggering outbox retry
  }
}
