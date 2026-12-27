package com.tomato_dev.entities.tracking.service;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import com.tomato_dev.entities.tracking.dto.TrackingSnapshot;

@Service
public class OrderTrackingService {
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderLocationService riderLocationService;
    private final EtaCalculator etaCalculator;
    private final TrackingEventPublisher publisher;

    public OrderTrackingService(OrderRepository orderRepository, UserRepository userRepository,
                                RestaurantRepository restaurantRepository, RiderRepository riderRepository,
                                RiderLocationService riderLocationService, EtaCalculator etaCalculator,
                                TrackingEventPublisher publisher) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.riderLocationService = riderLocationService;
        this.etaCalculator = etaCalculator;
        this.publisher = publisher;
    }

    @Transactional(readOnly = true)
    public SseEmitter subscribe(UUID orderId, String lastEventId) {
        User user = currentUser();
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        authorize(user, order);

        UUID riderId = order.getRider() == null ? null : order.getRider().getId();
        LatestRiderLocation location = riderId == null
                ? null : riderLocationService.getLatestLocation(riderId).orElse(null);
        var eta = etaCalculator.calculate(location, order.getRestaurant());
        TrackingSnapshot snapshot = new TrackingSnapshot(orderId, order.getStatus(), riderId,
                location == null ? null : location.latitude(),
                location == null ? null : location.longitude(), eta);
        return publisher.subscribe(orderId, snapshot, lastEventId,
                order.getRestaurant().getLatitude(), order.getRestaurant().getLongitude());
    }

    public void publishStatusAfterCommit(UUID orderId, com.tomato_dev.entities.common.enums.OrderStatus status,
                                         UUID riderId) {
        publisher.publishOrderStatus(orderId, status, riderId);
    }

    private void authorize(User user, OrderEntity order) {
        if (user.getRole() == Role.ADMIN) return;
        if (user.getRole() == Role.CUSTOMER && order.getCustomer().getId().equals(user.getId())) return;
        if (user.getRole() == Role.RESTAURANT) {
            var restaurant = restaurantRepository.findByUser_Id(user.getId()).orElse(null);
            if (restaurant != null && restaurant.getId().equals(order.getRestaurant().getId())) return;
        }
        if (user.getRole() == Role.RIDER) {
            Rider rider = riderRepository.findByUser_Id(user.getId()).orElse(null);
            if (rider != null && order.getRider() != null && rider.getId().equals(order.getRider().getId())) return;
        }
        throw new AccessDeniedException("You are not authorized to track this order");
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Authentication is required");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
    }
}
