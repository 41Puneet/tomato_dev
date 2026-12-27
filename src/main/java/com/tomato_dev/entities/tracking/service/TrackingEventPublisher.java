package com.tomato_dev.entities.tracking.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.tracking.dto.OrderStatusTrackingEvent;
import com.tomato_dev.entities.tracking.dto.RiderLocationTrackingEvent;
import com.tomato_dev.entities.tracking.dto.TrackingCompletedEvent;
import com.tomato_dev.entities.tracking.dto.TrackingEta;
import com.tomato_dev.entities.tracking.dto.TrackingEtaEvent;
import com.tomato_dev.entities.tracking.dto.TrackingSnapshot;

@Service
public class TrackingEventPublisher {
    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<Subscription>> subscriptions = new ConcurrentHashMap<>();
    private final AtomicLong eventSequence = new AtomicLong();
    private final long emitterTimeoutMillis;
    private final EtaCalculator etaCalculator;

    public TrackingEventPublisher(
            @Value("${app.tracking.sse-timeout-millis:1800000}") long emitterTimeoutMillis,
            EtaCalculator etaCalculator) {
        this.emitterTimeoutMillis = emitterTimeoutMillis;
        this.etaCalculator = etaCalculator;
    }

    public SseEmitter subscribe(UUID orderId, TrackingSnapshot snapshot, String lastEventId,
                                double restaurantLatitude, double restaurantLongitude) {
        SseEmitter emitter = new SseEmitter(emitterTimeoutMillis);
        Subscription subscription = new Subscription(emitter, orderId, snapshot.riderId(),
                restaurantLatitude, restaurantLongitude);
        subscriptions.computeIfAbsent(orderId, ignored -> new CopyOnWriteArrayList<>()).add(subscription);
        Runnable cleanup = () -> remove(subscription);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ignored -> cleanup.run());
        send(subscription, "tracking.snapshot", snapshot);
        return emitter;
    }

    public void publishOrderStatus(UUID orderId, OrderStatus status, UUID riderId) {
        OrderStatusTrackingEvent data = new OrderStatusTrackingEvent(orderId, status, Instant.now());
        forEach(orderId, subscription -> {
            subscription.riderId = riderId;
            send(subscription, "order.status", data);
            if (status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED) {
                send(subscription, "tracking.completed",
                        new TrackingCompletedEvent(orderId, status, Instant.now()));
                subscription.emitter.complete();
                remove(subscription);
            }
        });
    }

    public void publishRiderLocation(LatestRiderLocation location) {
        subscriptions.forEach((orderId, list) -> list.forEach(subscription -> {
            if (location.riderId().equals(subscription.riderId)) {
                TrackingEta eta = etaCalculator.calculate(location,
                        subscription.restaurantLatitude, subscription.restaurantLongitude);
                send(subscription, "rider.location", new RiderLocationTrackingEvent(
                        orderId, location.riderId(), location.latitude(), location.longitude(), eta,
                        location.lastSeen()));
                send(subscription, "tracking.eta",
                        new TrackingEtaEvent(orderId, location.riderId(), eta, Instant.now()));
            }
        }));
    }

    public int activeSubscriptionCount(UUID orderId) {
        return subscriptions.getOrDefault(orderId, new CopyOnWriteArrayList<>()).size();
    }

    @Scheduled(fixedDelayString = "${app.tracking.sse-heartbeat-millis:30000}")
    public void sendHeartbeats() {
        subscriptions.values().forEach(list -> list.forEach(subscription ->
                send(subscription, "heartbeat", Instant.now())));
    }

    private void forEach(UUID orderId, java.util.function.Consumer<Subscription> action) {
        List<Subscription> current = subscriptions.getOrDefault(orderId, new CopyOnWriteArrayList<>());
        current.forEach(action);
    }

    private void send(Subscription subscription, String name, Object data) {
        try {
            subscription.emitter.send(SseEmitter.event()
                    .id(Long.toString(eventSequence.incrementAndGet()))
                    .name(name)
                    .data(data, MediaType.APPLICATION_JSON));
        } catch (Exception ex) {
            remove(subscription);
            subscription.emitter.completeWithError(ex);
        }
    }

    private void remove(Subscription subscription) {
        CopyOnWriteArrayList<Subscription> current = subscriptions.get(subscription.orderId);
        if (current != null) {
            current.remove(subscription);
            if (current.isEmpty()) subscriptions.remove(subscription.orderId, current);
        }
    }

    private static final class Subscription {
        private final SseEmitter emitter;
        private final UUID orderId;
        private volatile UUID riderId;
        private final double restaurantLatitude;
        private final double restaurantLongitude;

        private Subscription(SseEmitter emitter, UUID orderId, UUID riderId,
                             double restaurantLatitude, double restaurantLongitude) {
            this.emitter = emitter;
            this.orderId = orderId;
            this.riderId = riderId;
            this.restaurantLatitude = restaurantLatitude;
            this.restaurantLongitude = restaurantLongitude;
        }
    }
}
