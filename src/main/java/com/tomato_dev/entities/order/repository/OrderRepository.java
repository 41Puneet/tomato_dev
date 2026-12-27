package com.tomato_dev.entities.order.repository;

import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.common.enums.OrderStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository
        extends JpaRepository<OrderEntity, UUID> {

    List<OrderEntity> findByCustomer_Id(UUID customerId);
    Optional<OrderEntity> findTopByCustomer_IdOrderByCreatedAtDesc(UUID customerId);

    List<OrderEntity> findByRestaurant_Id(UUID restaurantId);

    List<OrderEntity> findByStatus(OrderStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o
        FROM OrderEntity o
        WHERE o.id = :orderId
    """)
    Optional<OrderEntity> findByIdForUpdate(
            @Param("orderId") UUID orderId
    );
    
}
