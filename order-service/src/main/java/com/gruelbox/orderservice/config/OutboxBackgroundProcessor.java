package com.gruelbox.orderservice.config;

import com.gruelbox.transactionoutbox.TransactionOutbox;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically flushes the transactional outbox. Loops while {@link TransactionOutbox#flush()}
 * returns {@code true} so that a backlog drains quickly without waiting for the next tick.
 *
 * <p>Configured via {@code outbox.repeat-every} (ISO-8601 duration, e.g. {@code PT1S}).
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class OutboxBackgroundProcessor {

  private final TransactionOutbox outbox;

  @Scheduled(fixedRateString = "${outbox.repeat-every:PT1S}")
  void flush() {
    try {
      while (outbox.flush()) {
        log.debug("Outbox flushed a batch — checking for more");
      }
    } catch (Exception e) {
      log.error("Error flushing outbox — will retry on next tick", e);
    }
  }
}
