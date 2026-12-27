package com.tomato_dev.entities.support.service;

import java.util.Locale;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import com.tomato_dev.entities.support.dto.SupportAskRequest;
import com.tomato_dev.entities.support.dto.SupportAskResponse;
import com.tomato_dev.entities.tracking.service.EtaCalculator;

@Service
public class GroundedSupportService {
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final RiderLocationService locationService;
    private final EtaCalculator etaCalculator;

    public GroundedSupportService(UserRepository userRepository, OrderRepository orderRepository,
                                  RiderLocationService locationService, EtaCalculator etaCalculator) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.locationService = locationService;
        this.etaCalculator = etaCalculator;
    }

    @Transactional(readOnly = true)
    public SupportAskResponse ask(SupportAskRequest request) {
        User customer = currentUser();
        OrderEntity order = request.orderId() == null
                ? orderRepository.findTopByCustomer_IdOrderByCreatedAtDesc(customer.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("No order found for the customer"))
                : orderRepository.findById(request.orderId())
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new AccessDeniedException("You are not authorized to ask about this order");
        }

        Rider rider = order.getRider();
        LatestRiderLocation location = rider == null ? null
                : locationService.getLatestLocation(rider.getId()).orElse(null);
        var eta = etaCalculator.calculate(location, order.getRestaurant());
        String classification = classify(order, location, request.question());
        SupportAskResponse.SupportEvidence evidence = new SupportAskResponse.SupportEvidence(
                order.getStatus().name(), order.getCreatedAt(), order.getRestaurant().getRestaurantName(),
                rider == null ? null : rider.getId(),
                location == null ? null : location.latitude().doubleValue(),
                location == null ? null : location.longitude().doubleValue(),
                location == null ? null : location.lastSeen(),
                eta == null ? null : eta.estimatedTravelMinutes(),
                eta == null ? null : eta.estimatedArrivalAt());
        String answer = buildAnswer(request.question(), order, rider, location, eta, classification);
        return new SupportAskResponse(answer, order.getId(), true, "grounded-fallback", classification, evidence);
    }

    private String buildAnswer(String question, OrderEntity order, Rider rider,
                               LatestRiderLocation location, com.tomato_dev.entities.tracking.dto.TrackingEta eta,
                               String classification) {
        boolean late = question.toLowerCase(Locale.ROOT).contains("late");
        StringBuilder answer = new StringBuilder("According to the order data, your order is ")
                .append(order.getStatus()).append(".");
        if (late) answer.append(" A confirmed delay cause is ").append(classification).append(".");
        if (rider == null) answer.append(" No rider is assigned yet.");
        else if (location == null) answer.append(" The assigned rider's current location is unavailable.");
        else answer.append(" The latest rider location is available from the tracking service.");
        if (eta != null) answer.append(" The estimated travel time is ")
                .append(eta.estimatedTravelMinutes()).append(" minutes; this is not a guaranteed arrival time.");
        else answer.append(" An ETA is currently unavailable.");
        return answer.toString();
    }

    private String classify(OrderEntity order, LatestRiderLocation location, String question) {
        if (!question.toLowerCase(Locale.ROOT).contains("late")) return "UNKNOWN";
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) return "PAYMENT_DELAY";
        if (order.getStatus() == OrderStatus.READY && order.getRider() == null) return "DISPATCH_DELAY";
        return "UNKNOWN";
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
