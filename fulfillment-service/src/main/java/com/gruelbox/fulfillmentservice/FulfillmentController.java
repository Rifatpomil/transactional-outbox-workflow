package com.gruelbox.fulfillmentservice;

import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Downstream fulfillment endpoint. Configured to fail the first {@code failCount} calls so the
 * order-service can demonstrate the outbox retry behaviour. After that, every event is accepted and
 * logged.
 */
@RestController
@Slf4j
public class FulfillmentController {

  private final int failCount;
  private final AtomicInteger callCount = new AtomicInteger(0);
  private final CopyOnWriteArrayList<Map<String, Object>> received = new CopyOnWriteArrayList<>();

  public FulfillmentController(@Value("${fulfillment.fail-count:3}") int failCount) {
    this.failCount = failCount;
    log.info("Fulfillment service starting — will fail first {} call(s)", failCount);
  }

  @PostMapping("/fulfill")
  public void fulfill(@RequestBody Map<String, Object> event) {
    int attempt = callCount.incrementAndGet();
    if (attempt <= failCount) {
      log.warn(
          "Simulated failure on attempt {}/{} for event {}",
          attempt,
          failCount,
          event.get("eventId"));
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Simulated transient failure (attempt " + attempt + " of " + failCount + ")");
    }
    received.add(event);
    log.info(
        "Event accepted — type={} aggregateId={} eventId={}",
        event.get("eventType"),
        event.get("aggregateId"),
        event.get("eventId"));
  }

  /** Inspection endpoint — handy for demos and smoke-testing. */
  @GetMapping("/received")
  public CopyOnWriteArrayList<Map<String, Object>> getReceived() {
    return received;
  }

  /** Reset state — used by integration tests between runs. */
  @PostMapping("/reset")
  public void reset() {
    callCount.set(0);
    received.clear();
    log.info("State reset");
  }
}
