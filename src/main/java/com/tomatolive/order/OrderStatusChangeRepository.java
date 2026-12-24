package com.tomatolive.order;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OrderStatusChangeRepository extends JpaRepository<OrderStatusChange, UUID> {
}
