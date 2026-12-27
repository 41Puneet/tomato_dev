package com.tomato_dev.entities.dispatch.service;

import java.time.Instant;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OfferStatus;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.OutboxStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ConflictException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.dispatch.DispatchOffer;
import com.tomato_dev.entities.dispatch.OutboxEvent;
import com.tomato_dev.entities.dispatch.dto.RiderOfferResponse;
import com.tomato_dev.entities.dispatch.dto.RiderOffersResponse;
import com.tomato_dev.entities.dispatch.repository.DispatchOfferRepository;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.NearbyRiderResponse;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;

@Service
public class DispatchService {
    private final OrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final DispatchOfferRepository offerRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final RiderLocationService locationService;
    private final UserRepository userRepository;
    private final double radiusKilometers;
    private final long offerTimeoutSeconds;

    public DispatchService(OrderRepository orderRepository, RiderRepository riderRepository,
                           DispatchOfferRepository offerRepository, OutboxEventRepository outboxEventRepository,
                           RiderLocationService locationService, UserRepository userRepository,
                           @Value("${app.dispatch.radius-kilometers:5}") double radiusKilometers,
                           @Value("${app.dispatch.offer-timeout-seconds:30}") long offerTimeoutSeconds) {
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.locationService = locationService;
        this.userRepository = userRepository;
        this.radiusKilometers = radiusKilometers;
        this.offerTimeoutSeconds = offerTimeoutSeconds;
    }

    @Transactional
    public void dispatchOrder(UUID orderId) {
        OrderEntity order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.READY || order.getRider() != null) return;
        createNextOffer(order);
    }

    @Transactional
    public void expireOffer(UUID offerId) {
        DispatchOffer offer = offerRepository.findByIdForUpdate(offerId).orElse(null);
        if (offer == null || offer.getStatus() != OfferStatus.PENDING
                || offer.getExpiresAt().isAfter(Instant.now())) return;
        offer.setStatus(OfferStatus.EXPIRED);
        offer.setRespondedAt(Instant.now());
        offerRepository.save(offer);
        OrderEntity order = orderRepository.findByIdForUpdate(offer.getOrder().getId()).orElse(null);
        if (order != null && order.getStatus() == OrderStatus.READY && order.getRider() == null) {
            createNextOffer(order);
        }
    }

    @Transactional(noRollbackFor = ConflictException.class)
    public void acceptOffer(UUID riderId, UUID offerId) {
        User user = currentUser();
        DispatchOffer referenceOffer = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("Offer not found"));
        OrderEntity order = orderRepository.findByIdForUpdate(referenceOffer.getOrder().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        Rider requestedRider = riderRepository.findByIdForUpdate(riderId)
                .orElseThrow(() -> new ResourceNotFoundException("Rider not found"));
        authorizeRiderAccess(user, requestedRider);

        DispatchOffer offer = offerRepository.findByIdForUpdate(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("Offer not found"));
        if (!offer.getRider().getId().equals(riderId)
                || !offer.getOrder().getId().equals(order.getId())) {
            throw new AccessDeniedException("This offer does not belong to the rider");
        }

        if (offer.getStatus() != OfferStatus.PENDING) {
            throw new ConflictException("Offer is no longer pending");
        }
        if (!Instant.now().isBefore(offer.getExpiresAt())) {
            offer.setStatus(OfferStatus.EXPIRED);
            offer.setRespondedAt(Instant.now());
            offerRepository.save(offer);
            createNextOfferIfEligible(order);
            throw new ConflictException("Offer has expired");
        }
        if (order.getStatus() != OrderStatus.READY || order.getRider() != null) {
            throw new ConflictException("Order is no longer available for assignment");
        }
        if (!locationService.isOnline(riderId)) {
            offer.setStatus(OfferStatus.EXPIRED);
            offer.setRespondedAt(Instant.now());
            offerRepository.save(offer);
            createNextOfferIfEligible(order);
            throw new ConflictException("Rider is offline");
        }
        if ((long) requestedRider.getReservedCapacity() + order.getCapacityRequired()
                > requestedRider.getCapacity()) {
            offer.setStatus(OfferStatus.EXPIRED);
            offer.setRespondedAt(Instant.now());
            offerRepository.save(offer);
            createNextOfferIfEligible(order);
            throw new ConflictException("Rider does not have sufficient capacity");
        }

        order.setRider(requestedRider);
        requestedRider.setReservedCapacity(requestedRider.getReservedCapacity() + order.getCapacityRequired());
        offer.setStatus(OfferStatus.ACCEPTED);
        offer.setRespondedAt(Instant.now());
        orderRepository.save(order);
        riderRepository.save(requestedRider);
        offerRepository.save(offer);
        List<DispatchOffer> pending = offerRepository.findByOrderIdAndStatusForUpdate(order.getId(), OfferStatus.PENDING);
        pending.forEach(other -> {
            other.setStatus(OfferStatus.REJECTED);
            other.setRespondedAt(Instant.now());
        });
        offerRepository.saveAll(pending);
        OutboxEvent event = new OutboxEvent();
        event.setAggregateType("ORDER");
        event.setAggregateId(order.getId().toString());
        event.setEventType("OrderAssigned");
        event.setStatus(OutboxStatus.PENDING);
        event.setPayLoad("{\"type\":\"OrderAssigned\",\"orderId\":\""
                + order.getId() + "\",\"riderId\":\"" + riderId + "\"}");
        outboxEventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public RiderOffersResponse getOffers(UUID riderId) {
        User user = currentUser();
        Rider rider = riderRepository.findById(riderId)
                .orElseThrow(() -> new ResourceNotFoundException("Rider not found"));
        authorizeRiderAccess(user, rider);
        Instant now = Instant.now();
        List<RiderOfferResponse> offers = offerRepository.findByRider_IdAndStatus(riderId, OfferStatus.PENDING)
                .stream().filter(offer -> offer.getExpiresAt().isAfter(now))
                .map(offer -> new RiderOfferResponse(offer.getId(), offer.getOrder().getId()))
                .toList();
        return new RiderOffersResponse(offers);
    }

    @Transactional
    public void expireDueOffers() {
        offerRepository.findByStatusAndExpiresAtBefore(OfferStatus.PENDING, Instant.now())
                .forEach(offer -> expireOffer(offer.getId()));
    }

    private void createNextOfferIfEligible(OrderEntity order) {
        if (order.getStatus() == OrderStatus.READY && order.getRider() == null) createNextOffer(order);
    }

    private void createNextOffer(OrderEntity order) {
        Set<UUID> attempted = new HashSet<>(offerRepository.findByOrder_Id(order.getId()).stream()
                .map(offer -> offer.getRider().getId()).toList());
        List<NearbyRiderResponse> candidates = locationService.findNearbyRiders(
                order.getRestaurant().getLatitude(), order.getRestaurant().getLongitude(), radiusKilometers);
        for (NearbyRiderResponse candidate : candidates) {
            if (attempted.contains(candidate.riderId())) continue;
            Rider rider = riderRepository.findById(candidate.riderId()).orElse(null);
            if (rider == null || (long) rider.getReservedCapacity() + order.getCapacityRequired() > rider.getCapacity()) {
                continue;
            }
            DispatchOffer offer = new DispatchOffer();
            offer.setOrder(order);
            offer.setRider(rider);
            offer.setStatus(OfferStatus.PENDING);
            offer.setExpiresAt(Instant.now().plusSeconds(offerTimeoutSeconds));
            offerRepository.save(offer);
            return;
        }
    }

    private void authorizeRiderAccess(User user, Rider rider) {
        if (user.getRole() == Role.ADMIN) return;
        if (user.getRole() != Role.RIDER || rider.getUser() == null
                || !user.getId().equals(rider.getUser().getId())) {
            throw new AccessDeniedException("Rider access is not authorized");
        }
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
