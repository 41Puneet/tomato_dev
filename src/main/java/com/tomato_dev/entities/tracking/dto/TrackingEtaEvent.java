package com.tomato_dev.entities.tracking.dto;

import java.time.Instant;
import java.util.UUID;

public record TrackingEtaEvent(
        UUID orderId,
        UUID riderId,
        TrackingEta eta,
        Instant calculatedAt
) {}
