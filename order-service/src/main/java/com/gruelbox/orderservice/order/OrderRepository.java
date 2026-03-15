package com.gruelbox.orderservice.order;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

  List<Order> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

  List<Order> findAllByOrderByCreatedAtDesc(Pageable pageable);

  @Query("SELECT o FROM Order o WHERE o.createdAt >= :since ORDER BY o.createdAt DESC")
  List<Order> findSince(Instant since, Pageable pageable);

  long countByTenantId(String tenantId);

  long countByStatus(OrderStatus status);
}
