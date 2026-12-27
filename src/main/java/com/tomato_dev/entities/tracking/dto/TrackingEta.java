package com.tomato_dev.entities.tracking.dto;

import java.time.Instant;

public record TrackingEta(
        Integer estimatedTravelMinutes,
        Instant estimatedArrivalAt,
        Integer conservativeBufferMinutes,
        boolean guaranteed
) {}
