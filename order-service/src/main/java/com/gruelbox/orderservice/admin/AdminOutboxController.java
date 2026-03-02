package com.gruelbox.orderservice.admin;

import com.gruelbox.transactionoutbox.TransactionOutbox;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin API for managing dead-lettered (blocked) outbox entries. In production this should be
 * secured behind an auth layer — kept open here for demo clarity.
 */
@RestController
@RequestMapping("/admin/outbox")
@Slf4j
@RequiredArgsConstructor
public class AdminOutboxController {

  private final JdbcTemplate jdbcTemplate;
  private final TransactionOutbox outbox;

  /** Returns all outbox entries that have been blocked (exhausted their retry budget). */
  @GetMapping("/blocked")
  public List<Map<String, Object>> listBlocked() {
    return jdbcTemplate.queryForList(
        "SELECT id, topic, attempts, lastAttemptTime, nextAttemptTime FROM txno_outbox"
            + " WHERE blocked = true AND processed = false"
            + " ORDER BY lastAttemptTime DESC");
  }

  /** Returns a snapshot of all pending (not yet processed) outbox entries — useful for demos. */
  @GetMapping("/pending")
  public List<Map<String, Object>> listPending() {
    return jdbcTemplate.queryForList(
        "SELECT id, topic, attempts, blocked, nextAttemptTime FROM txno_outbox"
            + " WHERE processed = false"
            + " ORDER BY nextAttemptTime ASC");
  }

  /**
   * Resets the blocked flag and attempt count for an entry, placing it back in the processing
   * queue. The next flush() cycle will pick it up.
   */
  @PostMapping("/{id}/unblock")
  @Transactional
  public ResponseEntity<String> unblock(@PathVariable String id) {
    log.info("Admin requested unblock of outbox entry {}", id);
    boolean unblocked = outbox.unblock(id);
    if (unblocked) {
      log.info("Outbox entry {} unblocked successfully", id);
      return ResponseEntity.ok("Entry " + id + " unblocked — will be retried on next flush");
    } else {
      log.warn("Outbox entry {} was not found or already unblocked", id);
      return ResponseEntity.status(HttpStatus.NOT_FOUND)
          .body("Entry not found or already processing: " + id);
    }
  }

  /** Health summary — handy for dashboards and smoke tests. */
  @GetMapping("/summary")
  public Map<String, Object> summary() {
    Integer pending =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM txno_outbox WHERE processed = false AND blocked = false",
            Integer.class);
    Integer blocked =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM txno_outbox WHERE processed = false AND blocked = true",
            Integer.class);
    return Map.of(
        "pendingCount", pending == null ? 0 : pending,
        "blockedCount", blocked == null ? 0 : blocked,
        "asOf", Instant.now().toString());
  }
}
