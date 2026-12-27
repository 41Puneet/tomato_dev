package com.tomato_dev.entities.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.tomato_dev.entities.common.enums.OrderStatus;

public record OrderResponse(
        UUID id,
        UUID customerId,
        UUID restaurantId,
        UUID riderId,
        OrderStatus status,
        BigDecimal total,
        int capacityRequired,
        Instant createdAt,
        Instant updatedAt,
        List<OrderItemResponse> items
) {}
