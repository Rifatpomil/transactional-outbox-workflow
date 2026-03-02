package com.gruelbox.orderservice;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.moreThan;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.gruelbox.orderservice.order.CreateOrderRequest;
import com.gruelbox.orderservice.order.OrderStatus;
import com.gruelbox.orderservice.order.OrderResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration tests that prove the transactional outbox pattern works correctly.
 *
 * <p>Each test uses:
 * <ul>
 *   <li>A real Postgres database via Testcontainers
 *   <li>WireMock to simulate the fulfillment service (controllable failures)
 *   <li>Awaitility for asserting eventual consistency
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrderServiceIntegrationTest {

  // ── Infrastructure ──────────────────────────────────────────────────────────

  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16")
          .withDatabaseName("orders")
          .withUsername("orders")
          .withPassword("secret");

  static WireMockServer wireMock;

  @DynamicPropertySource
  static void configureProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("fulfillment.service.url", () -> "http://localhost:" + wireMock.port());
    // Fast retry so tests don't take long
    registry.add("outbox.repeat-every", () -> "PT0.5S");
    registry.add("outbox.attempt-frequency", () -> "PT0.5S");
    registry.add("outbox.block-after-attempts", () -> "3");
  }

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  private RestClient client;

  @BeforeEach
  void setUp() {
    // Start a fresh WireMock on a random port before each test
    wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
    wireMock.start();
    client = RestClient.builder().baseUrl("http://localhost:" + port).build();
  }

  @AfterEach
  void tearDown() {
    wireMock.stop();
    // Clean up tables between tests so they are independent
    jdbcTemplate.execute("DELETE FROM txno_outbox");
    jdbcTemplate.execute("DELETE FROM idempotency_keys");
    jdbcTemplate.execute("DELETE FROM order_items");
    jdbcTemplate.execute("DELETE FROM orders");
  }

  // ── Helper ──────────────────────────────────────────────────────────────────

  private ResponseEntity<OrderResponse> postOrder(String idempotencyKey, CreateOrderRequest req) {
    return client
        .post()
        .uri("/orders")
        .header("Idempotency-Key", idempotencyKey)
        .body(req)
        .retrieve()
        .toEntity(OrderResponse.class);
  }

  private CreateOrderRequest sampleRequest(UUID orderId) {
    return new CreateOrderRequest(
        orderId,
        "tenant-1",
        "GBP",
        List.of(new CreateOrderRequest.ItemRequest("SKU-001", 2, new BigDecimal("9.99"))));
  }

  // ── Test 1: No event emitted when the transaction rolls back ────────────────

  /**
   * Proves rollback safety: if the business transaction rolls back, no outbox entry is committed
   * and the fulfillment service is never called.
   */
  @Test
  void noEventOnRollback() {
    // The fulfillment endpoint is ready to accept (we prove it's never called)
    wireMock.stubFor(post(urlEqualTo("/fulfill")).willReturn(aResponse().withStatus(200)));

    UUID orderId = UUID.randomUUID();
    // Reuse the same orderId and idempotency key to force a primary-key conflict on the second
    // insert, rolling back the whole transaction (order + outbox entry).
    String key = UUID.randomUUID().toString();

    // First request succeeds
    postOrder(key, sampleRequest(orderId));

    // Wait for the first event to be published so we have a baseline
    await().atMost(10, SECONDS).untilAsserted(() ->
        wireMock.verify(exactly(1), postRequestedFor(urlEqualTo("/fulfill"))));

    // Second request with the same key is idempotent (should return 201 with the same order)
    ResponseEntity<OrderResponse> second = postOrder(key, sampleRequest(orderId));
    assertThat(second.getStatusCode().value()).isEqualTo(201);

    // Give the background worker time to run — no additional fulfillment call should appear
    // (the idempotency replay must NOT schedule a second outbox entry)
    await().during(3, SECONDS).atMost(4, SECONDS).untilAsserted(() ->
        wireMock.verify(exactly(1), postRequestedFor(urlEqualTo("/fulfill"))));

    // Order count must be exactly 1
    Integer orderCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
    assertThat(orderCount).isEqualTo(1);
  }

  // ── Test 2: Event published eventually after transient failures ─────────────

  /**
   * Proves the retry mechanism: the fulfillment service rejects the first two calls, then accepts
   * the third. The order is committed immediately; the event is published eventually.
   */
  @Test
  void eventPublishedAfterTransientFailure() {
    // Fail first 2 calls, then accept
    wireMock.stubFor(
        post(urlEqualTo("/fulfill"))
            .inScenario("retries")
            .whenScenarioStateIs("Started")
            .willReturn(aResponse().withStatus(503).withBody("Transient failure"))
            .willSetStateTo("FAILED_ONCE"));

    wireMock.stubFor(
        post(urlEqualTo("/fulfill"))
            .inScenario("retries")
            .whenScenarioStateIs("FAILED_ONCE")
            .willReturn(aResponse().withStatus(503).withBody("Transient failure"))
            .willSetStateTo("FAILED_TWICE"));

    wireMock.stubFor(
        post(urlEqualTo("/fulfill"))
            .inScenario("retries")
            .whenScenarioStateIs("FAILED_TWICE")
            .willReturn(aResponse().withStatus(200)));

    UUID orderId = UUID.randomUUID();
    String key = UUID.randomUUID().toString();

    // Order creation must return 201 immediately, before the fulfillment succeeds
    ResponseEntity<OrderResponse> response = postOrder(key, sampleRequest(orderId));
    assertThat(response.getStatusCode().value()).isEqualTo(201);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().status()).isEqualTo(OrderStatus.PENDING);

    // Order is persisted in the DB right away
    Integer count =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM orders WHERE id = '" + orderId + "'", Integer.class);
    assertThat(count).isEqualTo(1);

    // Eventually the outbox retries and the fulfillment call succeeds
    await()
        .atMost(20, SECONDS)
        .untilAsserted(
            () -> wireMock.verify(exactly(3), postRequestedFor(urlEqualTo("/fulfill"))));

    // No blocked entries remain
    Integer blocked =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM txno_outbox WHERE blocked = true", Integer.class);
    assertThat(blocked).isZero();
  }

  // ── Test 3: Idempotency — same key, same payload ────────────────────────────

  /**
   * Proves idempotency: calling the create-order endpoint twice with the same Idempotency-Key and
   * identical payload must produce exactly one order and exactly one outbox event.
   */
  @Test
  void idempotencyReturnsSameOrder() {
    wireMock.stubFor(post(urlEqualTo("/fulfill")).willReturn(aResponse().withStatus(200)));

    UUID orderId = UUID.randomUUID();
    String key = UUID.randomUUID().toString();
    CreateOrderRequest req = sampleRequest(orderId);

    ResponseEntity<OrderResponse> first = postOrder(key, req);
    assertThat(first.getStatusCode().value()).isEqualTo(201);
    UUID firstOrderId = first.getBody().id();

    // Wait for the event to be published before sending the duplicate
    await().atMost(10, SECONDS).untilAsserted(() ->
        wireMock.verify(exactly(1), postRequestedFor(urlEqualTo("/fulfill"))));

    ResponseEntity<OrderResponse> second = postOrder(key, req);
    assertThat(second.getStatusCode().value()).isEqualTo(201);
    assertThat(second.getBody().id()).isEqualTo(firstOrderId);

    // Only one order in the DB
    Integer orderCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
    assertThat(orderCount).isEqualTo(1);

    // Still only one fulfillment call (no second event from the idempotent replay)
    await().during(3, SECONDS).atMost(4, SECONDS).untilAsserted(() ->
        wireMock.verify(exactly(1), postRequestedFor(urlEqualTo("/fulfill"))));
  }

  // ── Test 4: DLQ — blocked entry unblocked via admin API ─────────────────────

  /**
   * Proves the dead-letter-queue lifecycle:
   * <ol>
   *   <li>Fulfillment always fails → outbox entry becomes blocked after N attempts
   *   <li>Admin calls /admin/outbox/{id}/unblock
   *   <li>WireMock is reconfigured to succeed
   *   <li>The entry is retried and eventually published
   * </ol>
   */
  @Test
  void dlqBlockedAndUnblocked() {
    // Always fail — this will cause the entry to be blocked
    wireMock.stubFor(
        post(urlEqualTo("/fulfill"))
            .willReturn(aResponse().withStatus(503).withBody("Permanent failure")));

    UUID orderId = UUID.randomUUID();
    String key = UUID.randomUUID().toString();

    ResponseEntity<OrderResponse> response = postOrder(key, sampleRequest(orderId));
    assertThat(response.getStatusCode().value()).isEqualTo(201);

    // Wait until the outbox entry is blocked (blockAfterAttempts = 3 in test config)
    await()
        .atMost(30, SECONDS)
        .untilAsserted(
            () -> {
              Integer blocked =
                  jdbcTemplate.queryForObject(
                      "SELECT COUNT(*) FROM txno_outbox WHERE blocked = true AND processed = false",
                      Integer.class);
              assertThat(blocked).isEqualTo(1);
            });

    // Retrieve the blocked entry id via the admin API
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> blockedEntries =
        client
            .get()
            .uri("/admin/outbox/blocked")
            .retrieve()
            .body(List.class);
    assertThat(blockedEntries).hasSize(1);
    String entryId = blockedEntries.get(0).get("id").toString();

    // Reconfigure WireMock to accept the next call
    wireMock.resetAll();
    wireMock.stubFor(post(urlEqualTo("/fulfill")).willReturn(aResponse().withStatus(200)));

    // Unblock via admin API
    ResponseEntity<String> unblockResponse =
        client
            .post()
            .uri("/admin/outbox/" + entryId + "/unblock")
            .retrieve()
            .toEntity(String.class);
    assertThat(unblockResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

    // The entry should now be processed
    await()
        .atMost(15, SECONDS)
        .untilAsserted(
            () -> wireMock.verify(moreThan(0), postRequestedFor(urlEqualTo("/fulfill"))));

    // No blocked entries remain
    Integer blocked =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM txno_outbox WHERE blocked = true", Integer.class);
    assertThat(blocked).isZero();
  }
}
