package com.tomato_dev.entities.tracking.dto;

import java.time.Instant;
import java.util.UUID;

import com.tomato_dev.entities.common.enums.OrderStatus;

public record OrderStatusTrackingEvent(
        UUID orderId,
        OrderStatus orderStatus,
        Instant changedAt
) {}
