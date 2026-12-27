package com.tomato_dev.entities.rider.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.NearbyRiderResponse;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.rider.dto.RiderLocationRequest;
import com.tomato_dev.entities.rider.dto.RiderLocationResponse;
import com.tomato_dev.entities.rider.repository.RiderRepository;

@Service
public class RiderLocationService {
    private final StringRedisTemplate redisTemplate;
    private final RiderRepository riderRepository;
    private final UserRepository userRepository;
    private final String locationsKey;
    private final String lastSeenKey;
    private final long offlineAfterSeconds;
    private final com.tomato_dev.entities.tracking.service.TrackingEventPublisher trackingEventPublisher;

    public RiderLocationService(
            StringRedisTemplate redisTemplate,
            RiderRepository riderRepository,
            UserRepository userRepository,
            com.tomato_dev.entities.tracking.service.TrackingEventPublisher trackingEventPublisher,
            @Value("${app.redis.rider-locations-key:tomato:riders:locations}") String locationsKey,
            @Value("${app.redis.rider-last-seen-key:tomato:riders:last-seen}") String lastSeenKey,
            @Value("${app.rider.location.offline-after-seconds:60}") long offlineAfterSeconds) {
        this.redisTemplate = redisTemplate;
        this.riderRepository = riderRepository;
        this.userRepository = userRepository;
        this.trackingEventPublisher = trackingEventPublisher;
        this.locationsKey = locationsKey;
        this.lastSeenKey = lastSeenKey;
        this.offlineAfterSeconds = offlineAfterSeconds;
    }

    public RiderLocationResponse updateLocation(UUID riderId, RiderLocationRequest request) {
        validateCoordinates(request);
        Rider rider = riderRepository.findById(riderId)
                .orElseThrow(() -> new ResourceNotFoundException("Rider not found"));
        authorizeUpdate(rider);

        Instant lastSeen = Instant.now();
        String member = riderId.toString();
        GeoOperations<String, String> geo = redisTemplate.opsForGeo();
        geo.add(locationsKey, new RedisGeoCommands.GeoLocation<>(
                member, new Point(request.longitude().doubleValue(), request.latitude().doubleValue())));
        redisTemplate.<Object, Object>opsForHash().put(
                lastSeenKey, member, Long.toString(lastSeen.toEpochMilli()));

        trackingEventPublisher.publishRiderLocation(
                new LatestRiderLocation(riderId, request.latitude(), request.longitude(), lastSeen));

        return new RiderLocationResponse(riderId, request.latitude(), request.longitude(), lastSeen, true);
    }

    /** Trusted internal initialization path used by the evaluation actor API. */
    public void initializeLocation(UUID riderId, BigDecimal latitude, BigDecimal longitude) {
        validateCoordinates(latitude.doubleValue(), longitude.doubleValue());
        Instant lastSeen = Instant.now();
        String member = riderId.toString();
        redisTemplate.opsForGeo().add(locationsKey, new RedisGeoCommands.GeoLocation<>(
                member, new Point(longitude.doubleValue(), latitude.doubleValue())));
        redisTemplate.<Object, Object>opsForHash().put(
                lastSeenKey, member, Long.toString(lastSeen.toEpochMilli()));
        trackingEventPublisher.publishRiderLocation(
                new LatestRiderLocation(riderId, latitude, longitude, lastSeen));
    }

    /** Returns only riders whose server-recorded last-seen timestamp is within the online window. */
    public List<NearbyRiderResponse> findNearbyRiders(double latitude, double longitude, double radiusKilometers) {
        validateCoordinates(latitude, longitude);
        if (radiusKilometers <= 0 || Double.isNaN(radiusKilometers) || Double.isInfinite(radiusKilometers)) {
            throw new BusinessException("Radius must be greater than zero");
        }

        GeoResults<RedisGeoCommands.GeoLocation<String>> results = redisTemplate.opsForGeo().radius(
                locationsKey,
                new Circle(new Point(longitude, latitude), new Distance(radiusKilometers, Metrics.KILOMETERS)),
                RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                        .includeCoordinates()
                        .includeDistance());
        if (results == null) {
            return List.of();
        }

        Instant now = Instant.now();
        HashOperations<String, Object, Object> lastSeen = redisTemplate.opsForHash();
        List<NearbyRiderResponse> nearby = new ArrayList<>();
        for (GeoResult<RedisGeoCommands.GeoLocation<String>> result : results) {
            String riderIdValue = result.getContent().getName();
            Instant timestamp = readLastSeen(lastSeen.get(lastSeenKey, riderIdValue));
            if (timestamp == null || isOffline(timestamp, now)) {
                continue;
            }
            Point point = result.getContent().getPoint();
            nearby.add(new NearbyRiderResponse(
                    UUID.fromString(riderIdValue),
                    BigDecimal.valueOf(point.getY()),
                    BigDecimal.valueOf(point.getX()),
                    result.getDistance().getValue(),
                    timestamp));
        }
        return nearby;
    }

    public boolean isOnline(UUID riderId) {
        Instant lastSeen = readLastSeen(redisTemplate.<Object, Object>opsForHash()
                .get(lastSeenKey, riderId.toString()));
        return lastSeen != null && !isOffline(lastSeen, Instant.now());
    }

    public java.util.Optional<LatestRiderLocation> getLatestLocation(UUID riderId) {
        List<Point> positions = redisTemplate.opsForGeo().position(locationsKey, riderId.toString());
        if (positions == null || positions.isEmpty() || positions.get(0) == null) {
            return java.util.Optional.empty();
        }
        Instant lastSeen = readLastSeen(redisTemplate.<Object, Object>opsForHash()
                .get(lastSeenKey, riderId.toString()));
        if (lastSeen == null || isOffline(lastSeen, Instant.now())) {
            return java.util.Optional.empty();
        }
        Point point = positions.get(0);
        return java.util.Optional.of(new LatestRiderLocation(
                riderId, BigDecimal.valueOf(point.getY()), BigDecimal.valueOf(point.getX()), lastSeen));
    }

    private void authorizeUpdate(Rider rider) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Authentication is required");
        }
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        if (user.getRole() != Role.RIDER || rider.getUser() == null
                || !user.getId().equals(rider.getUser().getId())) {
            throw new AccessDeniedException("A rider may update only their own location");
        }
    }

    private void validateCoordinates(RiderLocationRequest request) {
        if (request == null || request.latitude() == null || request.longitude() == null) {
            throw new BusinessException("Latitude and longitude are required");
        }
        validateCoordinates(request.latitude().doubleValue(), request.longitude().doubleValue());
    }

    private void validateCoordinates(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90
                || !Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new BusinessException("Latitude or longitude is outside its valid range");
        }
    }

    private Instant readLastSeen(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.ofEpochMilli(Long.parseLong(value.toString()));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean isOffline(Instant lastSeen, Instant now) {
        return lastSeen.plus(Duration.ofSeconds(offlineAfterSeconds)).isBefore(now);
    }
}
