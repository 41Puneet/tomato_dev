package com.tomato_dev.entities.tracking.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RiderLocationTrackingEvent(
        UUID orderId,
        UUID riderId,
        BigDecimal latitude,
        BigDecimal longitude,
        TrackingEta eta,
        Instant observedAt
) {}
