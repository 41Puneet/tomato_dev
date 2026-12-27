package com.tomato_dev.entities.rider.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.RiderLocationRequest;
import com.tomato_dev.entities.rider.dto.RiderLocationResponse;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.tracking.service.TrackingEventPublisher;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RiderLocationServiceTest {
    @Mock StringRedisTemplate redisTemplate;
    @Mock RiderRepository riderRepository;
    @Mock UserRepository userRepository;
    @Mock GeoOperations<String, String> geoOperations;
    @Mock HashOperations<String, Object, Object> hashOperations;
    @Mock TrackingEventPublisher trackingEventPublisher;

    private RiderLocationService service;
    private final UUID riderId = UUID.randomUUID();
    private User riderUser;
    private Rider rider;

    @BeforeEach
    void setUp() {
        service = new RiderLocationService(redisTemplate, riderRepository, userRepository,
                trackingEventPublisher, "locations", "last-seen", 60);
        when(redisTemplate.opsForGeo()).thenReturn(geoOperations);
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);

        riderUser = new User();
        riderUser.setId(UUID.randomUUID());
        riderUser.setEmail("rider@example.com");
        riderUser.setRole(Role.RIDER);
        rider = new Rider();
        rider.setId(riderId);
        rider.setUser(riderUser);
        when(riderRepository.findById(riderId)).thenReturn(Optional.of(rider));
        when(userRepository.findByEmail(riderUser.getEmail())).thenReturn(Optional.of(riderUser));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(riderUser.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_RIDER"))));
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void updatesValidLocationInGeoAndLastSeenHash() {
        RiderLocationResponse response = service.updateLocation(riderId,
                new RiderLocationRequest(new BigDecimal("28.6139"), new BigDecimal("77.2090")));

        assertEquals(riderId, response.riderId());
        assertTrue(response.online());
        verify(geoOperations).add("locations", new RedisGeoCommands.GeoLocation<>(
                riderId.toString(), new Point(77.2090, 28.6139)));
        verify(hashOperations).put("last-seen", riderId.toString(),
                Long.toString(response.lastSeen().toEpochMilli()));
    }

    @Test
    void rejectsInvalidCoordinates() {
        assertThrows(BusinessException.class, () -> service.updateLocation(riderId,
                new RiderLocationRequest(new BigDecimal("91"), BigDecimal.ZERO)));
        assertThrows(BusinessException.class, () -> service.updateLocation(riderId,
                new RiderLocationRequest(BigDecimal.ZERO, new BigDecimal("181"))));
        verify(riderRepository, never()).findById(any());
    }

    @Test
    void riderCannotUpdateAnotherRidersLocation() {
        User other = new User();
        other.setId(UUID.randomUUID());
        other.setEmail("other@example.com");
        other.setRole(Role.RIDER);
        when(userRepository.findByEmail(riderUser.getEmail())).thenReturn(Optional.of(other));

        assertThrows(AccessDeniedException.class, () -> service.updateLocation(riderId,
                new RiderLocationRequest(BigDecimal.ZERO, BigDecimal.ZERO)));
        verify(geoOperations, never()).add(any(String.class), any(RedisGeoCommands.GeoLocation.class));
    }

    @Test
    void rejectsUnknownRider() {
        UUID unknown = UUID.randomUUID();
        when(riderRepository.findById(unknown)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.updateLocation(unknown,
                new RiderLocationRequest(BigDecimal.ZERO, BigDecimal.ZERO)));
    }

    @Test
    void riderIsOnlineWithinSixtySecondsAndOfflineAfterSixtySeconds() {
        when(hashOperations.get("last-seen", riderId.toString()))
                .thenReturn(Long.toString(Instant.now().minusSeconds(59).toEpochMilli()))
                .thenReturn(Long.toString(Instant.now().minusSeconds(61).toEpochMilli()));

        assertTrue(service.isOnline(riderId));
        assertFalse(service.isOnline(riderId));
    }

    @Test
    void nearbyQueryExcludesOfflineRiders() {
        UUID onlineId = UUID.randomUUID();
        UUID offlineId = UUID.randomUUID();
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = new GeoResults<>(List.of(
                new GeoResult<>(new RedisGeoCommands.GeoLocation<>(onlineId.toString(), new Point(77.2, 28.6)),
                        new Distance(1)),
                new GeoResult<>(new RedisGeoCommands.GeoLocation<>(offlineId.toString(), new Point(77.3, 28.7)),
                        new Distance(2))));
        when(geoOperations.radius(any(String.class), any(Circle.class),
                any(RedisGeoCommands.GeoRadiusCommandArgs.class))).thenReturn(results);
        when(hashOperations.get("last-seen", onlineId.toString()))
                .thenReturn(Long.toString(Instant.now().minusSeconds(10).toEpochMilli()));
        when(hashOperations.get("last-seen", offlineId.toString()))
                .thenReturn(Long.toString(Instant.now().minusSeconds(61).toEpochMilli()));

        var nearby = service.findNearbyRiders(28.6, 77.2, 5);

        assertEquals(List.of(onlineId), nearby.stream().map(item -> item.riderId()).toList());
    }

    @Test
    void subsequentLocationUpdateReplacesTheSameGeoMember() {
        service.updateLocation(riderId, new RiderLocationRequest(BigDecimal.ONE, BigDecimal.TEN));
        service.updateLocation(riderId, new RiderLocationRequest(new BigDecimal("2"), new BigDecimal("20")));

        verify(geoOperations).add("locations", new RedisGeoCommands.GeoLocation<>(
                riderId.toString(), new Point(10, 1)));
        verify(geoOperations).add("locations", new RedisGeoCommands.GeoLocation<>(
                riderId.toString(), new Point(20, 2)));
    }
}
