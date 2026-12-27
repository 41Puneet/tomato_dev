package com.tomato_dev.entities.support.dto;

import java.time.Instant;
import java.util.UUID;

public record SupportAskResponse(
        String answer,
        UUID orderId,
        boolean grounded,
        String provider,
        String delayClassification,
        SupportEvidence evidence
) {
    public record SupportEvidence(
            String orderStatus,
            Instant orderCreatedAt,
            String restaurantName,
            UUID riderId,
            Double riderLatitude,
            Double riderLongitude,
            Instant riderLastSeen,
            Integer estimatedTravelMinutes,
            Instant estimatedArrivalAt
    ) {}
}
