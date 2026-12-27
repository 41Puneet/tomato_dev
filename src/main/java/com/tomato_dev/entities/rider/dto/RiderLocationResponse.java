package com.tomato_dev.entities.rider.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RiderLocationResponse(
        UUID riderId,
        BigDecimal latitude,
        BigDecimal longitude,
        Instant lastSeen,
        boolean online
) {}
