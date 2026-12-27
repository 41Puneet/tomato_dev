package com.tomato_dev.entities.rider.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record NearbyRiderResponse(
        UUID riderId,
        BigDecimal latitude,
        BigDecimal longitude,
        double distanceKilometers,
        Instant lastSeen
) {}
