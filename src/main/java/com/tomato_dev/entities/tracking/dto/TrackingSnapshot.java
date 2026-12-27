package com.tomato_dev.entities.tracking.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.tomato_dev.entities.common.enums.OrderStatus;

public record TrackingSnapshot(
        UUID orderId,
        OrderStatus orderStatus,
        UUID riderId,
        BigDecimal riderLatitude,
        BigDecimal riderLongitude,
        TrackingEta eta
) {}
