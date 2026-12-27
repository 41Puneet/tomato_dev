package com.tomato_dev.entities.support.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import com.tomato_dev.entities.support.dto.SupportAskRequest;
import com.tomato_dev.entities.support.dto.SupportAskResponse;
import com.tomato_dev.entities.tracking.dto.TrackingEta;
import com.tomato_dev.entities.tracking.service.EtaCalculator;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GroundedSupportServiceTest {
    @Mock UserRepository userRepository;
    @Mock OrderRepository orderRepository;
    @Mock RiderLocationService locationService;
    @Mock EtaCalculator etaCalculator;

    private User customer;
    private OrderEntity order;
    private GroundedSupportService service;

    @BeforeEach
    void setUp() {
        service = new GroundedSupportService(userRepository, orderRepository, locationService, etaCalculator);
        customer = user(Role.CUSTOMER, "customer@example.com");
        Restaurant restaurant = new Restaurant();
        restaurant.setRestaurantName("Test Restaurant");
        restaurant.setLatitude(28.6);
        restaurant.setLongitude(77.2);
        order = new OrderEntity();
        order.setId(UUID.randomUUID());
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.READY);
        order.setCreatedAt(Instant.now());
        when(userRepository.findByEmail(customer.getEmail())).thenReturn(Optional.of(customer));
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        when(locationService.getLatestLocation(anyUuid())).thenReturn(Optional.empty());
        when(etaCalculator.calculate(null, restaurant)).thenReturn(null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(customer.getEmail(), null, java.util.List.of()));
    }

    @AfterEach
    void clearContext() { SecurityContextHolder.clearContext(); }

    @Test
    void returnsDatabaseStatusAndDoesNotInventMissingLocationOrEta() {
        SupportAskResponse response = service.ask(new SupportAskRequest("Where is my order?", order.getId()));

        assertEquals("READY", response.evidence().orderStatus());
        assertNull(response.evidence().riderLatitude());
        assertNull(response.evidence().estimatedTravelMinutes());
        org.junit.jupiter.api.Assertions.assertTrue(response.answer().contains("unavailable"));
    }

    @Test
    void rejectsAnotherCustomersOrder() {
        User other = user(Role.CUSTOMER, "other@example.com");
        order.setCustomer(other);
        assertThrows(AccessDeniedException.class,
                () -> service.ask(new SupportAskRequest("Where is my order?", order.getId())));
    }

    @Test
    void classifiesInsufficientDelayEvidenceAsUnknown() {
        order.setStatus(OrderStatus.ACCEPTED);
        SupportAskResponse response = service.ask(new SupportAskRequest("Why is my order late?", order.getId()));
        assertEquals("UNKNOWN", response.delayClassification());
    }

    @Test
    void includesOnlyRetrievedLocationAndEta() {
        Rider rider = new Rider();
        rider.setId(UUID.randomUUID());
        order.setRider(rider);
        LatestRiderLocation location = new LatestRiderLocation(rider.getId(),
                new java.math.BigDecimal("28.61"), new java.math.BigDecimal("77.21"), Instant.now());
        TrackingEta eta = new TrackingEta(12, Instant.now().plusSeconds(720), 5, false);
        when(locationService.getLatestLocation(rider.getId())).thenReturn(Optional.of(location));
        when(etaCalculator.calculate(location, order.getRestaurant())).thenReturn(eta);

        SupportAskResponse response = service.ask(new SupportAskRequest("Where is my order?", order.getId()));
        assertEquals(28.61, response.evidence().riderLatitude());
        assertEquals(12, response.evidence().estimatedTravelMinutes());
    }

    private User user(Role role, String email) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setRole(role);
        user.setEmail(email);
        return user;
    }

    private UUID anyUuid() { return org.mockito.ArgumentMatchers.any(); }
}
