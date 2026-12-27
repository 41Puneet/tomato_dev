package com.tomato_dev.entities.tracking.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import com.tomato_dev.entities.tracking.dto.TrackingSnapshot;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderTrackingServiceTest {
    @Mock OrderRepository orderRepository;
    @Mock UserRepository userRepository;
    @Mock RestaurantRepository restaurantRepository;
    @Mock RiderRepository riderRepository;
    @Mock RiderLocationService locationService;
    @Mock TrackingEventPublisher publisher;
    @Mock EtaCalculator etaCalculator;

    private OrderTrackingService service;
    private User customer;
    private OrderEntity order;
    private Restaurant restaurant;

    @BeforeEach
    void setUp() {
        service = new OrderTrackingService(orderRepository, userRepository, restaurantRepository,
                riderRepository, locationService, etaCalculator, publisher);
        customer = user(Role.CUSTOMER, "customer@example.com");
        restaurant = new Restaurant();
        restaurant.setId(UUID.randomUUID());
        restaurant.setLatitude(28.6);
        restaurant.setLongitude(77.2);
        order = new OrderEntity();
        order.setId(UUID.randomUUID());
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.READY);
        when(userRepository.findByEmail(customer.getEmail())).thenReturn(Optional.of(customer));
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(customer.getEmail(), null, java.util.List.of()));
        when(publisher.subscribe(any(), any(), any(), any(Double.class), any(Double.class)))
                .thenReturn(new SseEmitter());
    }

    @Test
    void authorizedCustomerReceivesInitialSnapshot() {
        service.subscribe(order.getId(), null);

        ArgumentCaptor<TrackingSnapshot> snapshot = ArgumentCaptor.forClass(TrackingSnapshot.class);
        verify(publisher).subscribe(eq(order.getId()), snapshot.capture(), eq(null), eq(28.6), eq(77.2));
        assertEquals(order.getId(), snapshot.getValue().orderId());
        assertEquals(OrderStatus.READY, snapshot.getValue().orderStatus());
        assertEquals(null, snapshot.getValue().riderId());
        assertEquals(null, snapshot.getValue().eta());
    }

    @Test
    void unauthorizedCustomerIsRejectedBeforeEmitterCreation() {
        User other = user(Role.CUSTOMER, "other@example.com");
        when(userRepository.findByEmail(customer.getEmail())).thenReturn(Optional.of(other));

        assertThrows(AccessDeniedException.class, () -> service.subscribe(order.getId(), null));
    }

    @Test
    void assignedRiderLocationAndEtaAreIncludedInSnapshot() {
        User riderUser = user(Role.RIDER, "rider@example.com");
        Rider rider = new Rider();
        rider.setId(UUID.randomUUID());
        rider.setUser(riderUser);
        order.setRider(rider);
        LatestRiderLocation location = new LatestRiderLocation(rider.getId(),
                new BigDecimal("28.61"), new BigDecimal("77.21"), Instant.now());
        when(locationService.getLatestLocation(rider.getId())).thenReturn(Optional.of(location));
        var eta = new com.tomato_dev.entities.tracking.dto.TrackingEta(10, Instant.now().plusSeconds(600), 5, false);
        when(etaCalculator.calculate(location, restaurant)).thenReturn(eta);

        service.subscribe(order.getId(), "42");

        ArgumentCaptor<TrackingSnapshot> snapshot = ArgumentCaptor.forClass(TrackingSnapshot.class);
        verify(publisher).subscribe(eq(order.getId()), snapshot.capture(), eq("42"), eq(28.6), eq(77.2));
        assertEquals(rider.getId(), snapshot.getValue().riderId());
        assertEquals(eta, snapshot.getValue().eta());
    }

    private User user(Role role, String email) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setRole(role);
        user.setEmail(email);
        return user;
    }
}
