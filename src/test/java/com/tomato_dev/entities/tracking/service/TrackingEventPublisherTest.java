package com.tomato_dev.entities.tracking.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.tracking.dto.TrackingSnapshot;

class TrackingEventPublisherTest {
    @Test
    void completedStatusCleansUpConnection() {
        TrackingEventPublisher publisher = new TrackingEventPublisher(60000, new EtaCalculator(25, 5));
        UUID orderId = UUID.randomUUID();
        publisher.subscribe(orderId, new TrackingSnapshot(orderId, OrderStatus.READY, null,
                null, null, null), null, 28.6, 77.2);

        publisher.publishOrderStatus(orderId, OrderStatus.CANCELLED, null);

        assertEquals(0, publisher.activeSubscriptionCount(orderId));
    }

    @Test
    void locationUpdatesAreIgnoredForUnrelatedRider() {
        TrackingEventPublisher publisher = new TrackingEventPublisher(60000, new EtaCalculator(25, 5));
        UUID orderId = UUID.randomUUID();
        UUID assignedRider = UUID.randomUUID();
        publisher.subscribe(orderId, new TrackingSnapshot(orderId, OrderStatus.READY, assignedRider,
                null, null, null), null, 28.6, 77.2);

        publisher.publishRiderLocation(new LatestRiderLocation(UUID.randomUUID(),
                BigDecimal.ONE, BigDecimal.ONE, Instant.now()));

        assertEquals(1, publisher.activeSubscriptionCount(orderId));
    }
}
