package com.gruelbox.orderservice.order;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
@Slf4j
@RequiredArgsConstructor
public class OrderController {

  private final OrderService orderService;

  /**
   * Creates an order. The {@code Idempotency-Key} header makes this endpoint safe to retry — a
   * duplicate request with the same key and payload returns the original response without creating
   * a second order.
   */
  @PostMapping
  public ResponseEntity<OrderResponse> createOrder(
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody CreateOrderRequest request) {

    Order order = orderService.createOrder(idempotencyKey, request);
    OrderResponse response = toResponse(order);
    return ResponseEntity.created(URI.create("/orders/" + order.getId())).body(response);
  }

  @GetMapping
  public List<OrderResponse> listOrders(
      @RequestParam(required = false) String tenantId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return orderService.listOrders(tenantId, page, size).stream().map(this::toResponse).toList();
  }

  @GetMapping("/stats")
  public OrderStats getStats() {
    return orderService.getStats();
  }

  @GetMapping("/{id}")
  public OrderResponse getOrder(@PathVariable UUID id) {
    return toResponse(orderService.getOrder(id));
  }

  @ExceptionHandler(NoSuchElementException.class)
  ResponseEntity<String> handleNotFound(NoSuchElementException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ex.getMessage());
  }

  @ExceptionHandler(OrderService.IdempotencyConflictException.class)
  ResponseEntity<String> handleConflict(OrderService.IdempotencyConflictException ex) {
    return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(ex.getMessage());
  }

  private OrderResponse toResponse(Order order) {
    return new OrderResponse(
        order.getId(),
        order.getTenantId(),
        order.getStatus(),
        order.getTotalAmount(),
        order.getCurrency(),
        order.getCreatedAt(),
        order.getItems().stream()
            .map(
                i ->
                    new OrderResponse.ItemResponse(
                        i.getId(), i.getSku(), i.getQty(), i.getUnitPrice()))
            .toList());
  }
}
