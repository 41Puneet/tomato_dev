package com.tomato_dev.entities.order.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato_dev.entities.order.OrderItem;

public interface OrderItemRepository extends JpaRepository<OrderItem,UUID>{
    
    List<OrderItem>findByOrder_Id(UUID orderId);
}
