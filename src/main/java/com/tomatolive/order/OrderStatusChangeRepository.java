package com.tomatolive.order;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OrderStatusChangeRepository extends JpaRepository<OrderStatusChange, UUID> {

    List<OrderStatusChange> findByOrderIdOrderByChangedAt(UUID orderId);
}
