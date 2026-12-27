package com.tomato_dev.entities.order.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.enums.OutboxStatus;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ConflictException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.order.IdempotencyRecord;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.OrderItem;
import com.tomato_dev.entities.order.dto.CreateOrderItemRequest;
import com.tomato_dev.entities.order.dto.CreateOrderRequest;
import com.tomato_dev.entities.order.dto.OrderItemResponse;
import com.tomato_dev.entities.order.dto.OrderResponse;
import com.tomato_dev.entities.order.repository.IdempotencyRecordRepository;
import com.tomato_dev.entities.order.repository.OrderItemRepository;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.MenuItem;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.restaurant.repository.MenuItemRepository;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.dispatch.OutboxEvent;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;
import com.tomato_dev.entities.tracking.service.TrackingEventPublisher;

@Service
public class OrderService {

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final RiderRepository riderRepository;
    private final OrderStateMachine orderStateMachine;
    private final OutboxEventRepository outboxEventRepository;
    private final TrackingEventPublisher trackingEventPublisher;

    @Autowired
    public OrderService(
            UserRepository userRepository,
            RestaurantRepository restaurantRepository,
            MenuItemRepository menuItemRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            RiderRepository riderRepository,
            OrderStateMachine orderStateMachine,
            OutboxEventRepository outboxEventRepository,
            TrackingEventPublisher trackingEventPublisher) {
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.riderRepository = riderRepository;
        this.orderStateMachine = orderStateMachine;
        this.outboxEventRepository = outboxEventRepository;
        this.trackingEventPublisher = trackingEventPublisher;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request, String idempotencyKey) {
        if (!StringUtils.hasText(idempotencyKey)) {
            throw new BusinessException("Idempotency-Key header is required");
        }
        if (idempotencyKey.length() > 255) {
            throw new BusinessException("Idempotency-Key must not exceed 255 characters");
        }

        User customer = lockCurrentUser();
        String requestHash = hashRequest(request);
        var existing = idempotencyRecordRepository
                .findByCustomer_IdAndIdempotencyKey(customer.getId(), idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new ConflictException("Idempotency-Key was already used with a different request");
            }
            return toResponse(record.getOrder());
        }

        Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (!restaurant.isActive()) {
            throw new BusinessException("Restaurant is inactive");
        }

        List<UUID> menuItemIds = request.items().stream()
                .map(CreateOrderItemRequest::menuItemId)
                .toList();
        if (new HashSet<>(menuItemIds).size() != menuItemIds.size()) {
            throw new BusinessException("The same menu item cannot appear more than once");
        }

        List<MenuItem> menuItems = menuItemRepository
                .findAllByIdInAndRestaurant_Id(menuItemIds, restaurant.getId());
        if (menuItems.size() != menuItemIds.size()) {
            throw new ResourceNotFoundException(
                    "One or more menu items do not belong to the restaurant");
        }

        var menuById = menuItems.stream()
                .collect(java.util.stream.Collectors.toMap(MenuItem::getId, item -> item));
        BigDecimal total = BigDecimal.ZERO;
        int capacityRequired = 0;
        OrderEntity order = new OrderEntity();
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.PENDING_PAYMENT);

        List<OrderItem> snapshots = new java.util.ArrayList<>();
        for (CreateOrderItemRequest itemRequest : request.items()) {
            MenuItem menuItem = menuById.get(itemRequest.menuItemId());
            if (!Boolean.TRUE.equals(menuItem.getActive())) {
                throw new BusinessException("Menu item is inactive: " + menuItem.getName());
            }
            int quantity = itemRequest.quantity();
            if (quantity <= 0) {
                throw new BusinessException("Quantity must be greater than zero");
            }
            total = total.add(menuItem.getPrice().multiply(BigDecimal.valueOf(quantity)));
            capacityRequired += menuItem.getCapacityUnits() * quantity;

            OrderItem snapshot = new OrderItem();
            snapshot.setOrder(order);
            snapshot.setItemName(menuItem.getName());
            snapshot.setUnitPrice(menuItem.getPrice());
            snapshot.setQuantity(quantity);
            snapshot.setCapacityUnits(menuItem.getCapacityUnits());
            snapshots.add(snapshot);
        }

        order.setTotal(total);
        order.setCapacityRequired(capacityRequired);
        orderRepository.save(order);
        orderItemRepository.saveAll(snapshots);

        IdempotencyRecord record = new IdempotencyRecord();
        record.setCustomer(customer);
        record.setIdempotencyKey(idempotencyKey);
        record.setRequestHash(requestHash);
        record.setOrder(order);
        idempotencyRecordRepository.save(record);
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(UUID orderId) {
        User user = currentUser();
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        authorizeRead(user, order);
        return toResponse(order);
    }

    @Transactional
    public OrderResponse updateStatus(UUID orderId, OrderStatus nextStatus) {
        User user = currentUser();
        OrderEntity order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT
                && nextStatus == OrderStatus.PLACED) {
            throw new BusinessException(
                    "Only the payment workflow may place a pending order");
        }
        authorizeStatusUpdate(user, order, nextStatus);
        orderStateMachine.validateTransition(order.getStatus(), nextStatus);
        OrderStatus previousStatus = order.getStatus();
        order.setStatus(nextStatus);
        if (nextStatus == OrderStatus.READY && previousStatus != OrderStatus.READY) {
            OutboxEvent event = new OutboxEvent();
            event.setAggregateType("ORDER");
            event.setAggregateId(order.getId().toString());
            event.setEventType("OrderReady");
            event.setStatus(OutboxStatus.PENDING);
            event.setPayLoad("{\"type\":\"OrderReady\",\"orderId\":\""
                    + order.getId() + "\"}");
            outboxEventRepository.save(event);
        }
        if ((nextStatus == OrderStatus.DELIVERED || nextStatus == OrderStatus.CANCELLED)
                && order.getRider() != null) {
            Rider assignedRider = riderRepository.findByIdForUpdate(order.getRider().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Assigned rider not found"));
            int released = Math.max(0, order.getCapacityRequired());
            assignedRider.setReservedCapacity(Math.max(0, assignedRider.getReservedCapacity() - released));
            riderRepository.save(assignedRider);
        }
        publishStatusAfterCommit(order.getId(), nextStatus,
                order.getRider() == null ? null : order.getRider().getId());
        return toResponse(order);
    }

    private void publishStatusAfterCommit(UUID orderId, OrderStatus status, UUID riderId) {
        Runnable publish = () -> trackingEventPublisher.publishOrderStatus(orderId, status, riderId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }

    private User lockCurrentUser() {
        User user = currentUser();
        return userRepository.findByIdForUpdate(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !StringUtils.hasText(authentication.getName())) {
            throw new BusinessException("Authentication is required");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
    }

    private void authorizeRead(User user, OrderEntity order) {
        if (hasRole(user, Role.ADMIN)) return;
        if (hasRole(user, Role.CUSTOMER) && order.getCustomer().getId().equals(user.getId())) return;
        if (hasRole(user, Role.RESTAURANT)) {
            Restaurant restaurant = restaurantRepository.findByUser_Id(user.getId()).orElse(null);
            if (restaurant != null && order.getRestaurant().getId().equals(restaurant.getId())) return;
        }
        if (hasRole(user, Role.RIDER)) {
            Rider rider = riderRepository.findByUser_Id(user.getId()).orElse(null);
            if (rider != null && order.getRider() != null
                    && order.getRider().getId().equals(rider.getId())) return;
        }
        throw new AccessDeniedException("You are not authorized to access this order");
    }

    private void authorizeStatusUpdate(User user, OrderEntity order, OrderStatus nextStatus) {
        if (hasRole(user, Role.ADMIN)) return;
        if (hasRole(user, Role.RESTAURANT)) {
            Restaurant restaurant = restaurantRepository.findByUser_Id(user.getId()).orElse(null);
            if (restaurant != null && order.getRestaurant().getId().equals(restaurant.getId())
                    && (nextStatus == OrderStatus.ACCEPTED
                    || nextStatus == OrderStatus.READY
                    || nextStatus == OrderStatus.CANCELLED)) return;
        }
        if (hasRole(user, Role.RIDER)) {
            Rider rider = riderRepository.findByUser_Id(user.getId()).orElse(null);
            if (rider != null && order.getRider() != null
                    && order.getRider().getId().equals(rider.getId())
                    && (nextStatus == OrderStatus.PICKED_UP
                    || nextStatus == OrderStatus.DELIVERED)) return;
        }
        if (hasRole(user, Role.CUSTOMER)
                && order.getCustomer().getId().equals(user.getId())
                && nextStatus == OrderStatus.CANCELLED) return;
        throw new AccessDeniedException("You are not authorized to update this order status");
    }

    private boolean hasRole(User user, Role role) {
        return user.getRole() == role;
    }

    private OrderResponse toResponse(OrderEntity order) {
        List<OrderItemResponse> items = orderItemRepository.findByOrder_Id(order.getId()).stream()
                .map(item -> new OrderItemResponse(item.getId(), item.getItemName(), item.getQuantity(),
                        item.getUnitPrice(), item.getCapacityUnits()))
                .toList();
        return new OrderResponse(order.getId(), order.getCustomer().getId(), order.getRestaurant().getId(),
                order.getRider() == null ? null : order.getRider().getId(), order.getStatus(), order.getTotal(),
                order.getCapacityRequired(), order.getCreatedAt(), order.getUpdatedAt(), items);
    }

    private String hashRequest(CreateOrderRequest request) {
        String canonical = request.restaurantId() + "|" + request.items().stream()
                .map(item -> item.menuItemId() + ":" + item.quantity())
                .collect(java.util.stream.Collectors.joining("|"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest) result.append(String.format("%02x", value));
            return result.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
