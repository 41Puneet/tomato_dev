package com.tomato_dev.entities.dispatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OfferStatus;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.ConflictException;
import com.tomato_dev.entities.dispatch.DispatchOffer;
import com.tomato_dev.entities.dispatch.repository.DispatchOfferRepository;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.NearbyRiderResponse;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DispatchServiceTest {
    @Mock OrderRepository orderRepository;
    @Mock RiderRepository riderRepository;
    @Mock DispatchOfferRepository offerRepository;
    @Mock OutboxEventRepository outboxRepository;
    @Mock RiderLocationService locationService;
    @Mock UserRepository userRepository;

    private DispatchService service;
    private OrderEntity order;
    private Rider rider;
    private UUID orderId;
    private UUID riderId;

    @BeforeEach
    void setUp() {
        service = new DispatchService(orderRepository, riderRepository, offerRepository, outboxRepository,
                locationService, userRepository, 5, 30);
        orderId = UUID.randomUUID();
        riderId = UUID.randomUUID();
        Restaurant restaurant = new Restaurant();
        restaurant.setId(UUID.randomUUID());
        restaurant.setLatitude(28.6);
        restaurant.setLongitude(77.2);
        order = new OrderEntity();
        order.setId(orderId);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.READY);
        order.setCapacityRequired(2);
        rider = new Rider();
        rider.setId(riderId);
        rider.setCapacity(4);
        rider.setReservedCapacity(0);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(offerRepository.findByOrder_Id(orderId)).thenReturn(List.of());
        when(riderRepository.findById(riderId)).thenReturn(Optional.of(rider));
        when(locationService.findNearbyRiders(28.6, 77.2, 5))
                .thenReturn(List.of(new NearbyRiderResponse(riderId, null, null, 1, Instant.now())));
    }

    @Test
    void createsOfferForNearestEligibleRider() {
        service.dispatchOrder(orderId);

        verify(offerRepository).save(any(DispatchOffer.class));
    }

    @Test
    void excludesRiderWithoutEnoughCapacity() {
        rider.setCapacity(1);

        service.dispatchOrder(orderId);

        org.mockito.Mockito.verify(offerRepository, org.mockito.Mockito.never()).save(any(DispatchOffer.class));
    }

    @Test
    void lateAcceptanceExpiresOfferAndRejectsIt() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("rider@example.com");
        user.setRole(Role.RIDER);
        rider.setUser(user);
        DispatchOffer offer = new DispatchOffer();
        offer.setId(UUID.randomUUID());
        offer.setOrder(order);
        offer.setRider(rider);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(Instant.now().minusSeconds(1));
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(riderRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
        when(offerRepository.findById(offer.getId())).thenReturn(Optional.of(offer));
        when(offerRepository.findByIdForUpdate(offer.getId())).thenReturn(Optional.of(offer));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_RIDER"))));
        assertThrows(ConflictException.class, () -> service.acceptOffer(riderId, offer.getId()));
        assertEquals(OfferStatus.EXPIRED, offer.getStatus());
        SecurityContextHolder.clearContext();
    }
}
