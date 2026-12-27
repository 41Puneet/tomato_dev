package com.tomato_dev.entities.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ConflictException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.order.IdempotencyRecord;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.dto.CreateOrderItemRequest;
import com.tomato_dev.entities.order.dto.CreateOrderRequest;
import com.tomato_dev.entities.order.repository.IdempotencyRecordRepository;
import com.tomato_dev.entities.order.repository.OrderItemRepository;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.MenuItem;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.restaurant.repository.MenuItemRepository;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;
import com.tomato_dev.entities.tracking.service.TrackingEventPublisher;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderServiceTest {

    @Mock UserRepository userRepository;
    @Mock RestaurantRepository restaurantRepository;
    @Mock MenuItemRepository menuItemRepository;
    @Mock OrderRepository orderRepository;
    @Mock OrderItemRepository orderItemRepository;
    @Mock IdempotencyRecordRepository idempotencyRecordRepository;
    @Mock RiderRepository riderRepository;
    @Mock OutboxEventRepository outboxEventRepository;
    @Mock TrackingEventPublisher trackingEventPublisher;

    private OrderService service;
    private final UUID customerId = UUID.randomUUID();
    private final UUID restaurantId = UUID.randomUUID();
    private final UUID menuItemId = UUID.randomUUID();
    private User customer;
    private Restaurant restaurant;
    private MenuItem menuItem;

    @BeforeEach
    void setUp() {
        service = new OrderService(userRepository, restaurantRepository, menuItemRepository,
                orderRepository, orderItemRepository, idempotencyRecordRepository,
                riderRepository, new OrderStateMachine(), outboxEventRepository, trackingEventPublisher);

        customer = new User();
        customer.setId(customerId);
        customer.setEmail("customer@example.com");
        customer.setRole(Role.CUSTOMER);
        restaurant = new Restaurant();
        restaurant.setId(restaurantId);
        restaurant.setActive(true);
        menuItem = new MenuItem();
        menuItem.setId(menuItemId);
        menuItem.setRestaurant(restaurant);
        menuItem.setName("Pizza");
        menuItem.setPrice(new BigDecimal("12.50"));
        menuItem.setCapacityUnits(2);
        menuItem.setActive(true);

        when(userRepository.findByEmail(customer.getEmail())).thenReturn(Optional.of(customer));
        when(userRepository.findByIdForUpdate(customerId)).thenReturn(Optional.of(customer));
        when(orderItemRepository.findByOrder_Id(any())).thenReturn(List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(customer.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsOrderFromDatabaseMenuItemSnapshot() {
        stubCreation();
        CreateOrderRequest request = request(2);

        var response = service.createOrder(request, "key-1");

        assertEquals(new BigDecimal("25.00"), response.total());
        assertEquals(4, response.capacityRequired());
        verify(userRepository).findByIdForUpdate(customerId);
        verify(orderItemRepository).saveAll(any());
        verify(idempotencyRecordRepository).save(any(IdempotencyRecord.class));
    }

    @Test
    void rejectsInactiveMenuItem() {
        stubCreation();
        menuItem.setActive(false);
        assertThrows(BusinessException.class, () -> service.createOrder(request(1), "key-1"));
    }

    @Test
    void rejectsInvalidRestaurant() {
        when(idempotencyRecordRepository.findByCustomer_IdAndIdempotencyKey(customerId, "key-1"))
                .thenReturn(Optional.empty());
        when(restaurantRepository.findById(restaurantId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.createOrder(request(1), "key-1"));
    }

    @Test
    void rejectsInvalidQuantity() {
        stubCreation();
        assertThrows(BusinessException.class, () -> service.createOrder(request(0), "key-1"));
    }

    @Test
    void usesDatabasePriceInsteadOfAnyClientPriceField() {
        stubCreation();
        var response = service.createOrder(request(1), "key-1");
        assertEquals(new BigDecimal("12.50"), response.total());
    }

    @Test
    void rejectsMenuItemFromAnotherRestaurant() {
        when(idempotencyRecordRepository.findByCustomer_IdAndIdempotencyKey(customerId, "key-1"))
                .thenReturn(Optional.empty());
        when(restaurantRepository.findById(restaurantId)).thenReturn(Optional.of(restaurant));
        when(menuItemRepository.findAllByIdInAndRestaurant_Id(List.of(menuItemId), restaurantId))
                .thenReturn(List.of());
        assertThrows(ResourceNotFoundException.class, () -> service.createOrder(request(1), "key-1"));
    }

    @Test
    void repeatedIdenticalRequestReturnsExistingOrder() {
        stubCreation();
        OrderEntity existingOrder = new OrderEntity();
        existingOrder.setId(UUID.randomUUID());
        existingOrder.setCustomer(customer);
        existingOrder.setRestaurant(restaurant);
        existingOrder.setTotal(new BigDecimal("12.50"));
        existingOrder.setStatus(OrderStatus.PENDING_PAYMENT);
        IdempotencyRecord existing = new IdempotencyRecord();
        existing.setCustomer(customer);
        existing.setIdempotencyKey("key-1");
        existing.setRequestHash(hash(request(1)));
        existing.setOrder(existingOrder);
        service.createOrder(request(1), "key-1");

        when(idempotencyRecordRepository.findByCustomer_IdAndIdempotencyKey(customerId, "key-1"))
                .thenReturn(Optional.of(existing));
        var response = service.createOrder(request(1), "key-1");
        assertEquals(existingOrder.getId(), response.id());
    }

    @Test
    void rejectsIdempotencyKeyWithDifferentPayload() {
        stubCreation();
        service.createOrder(request(1), "key-1");
        when(idempotencyRecordRepository.findByCustomer_IdAndIdempotencyKey(customerId, "key-1"))
                .thenReturn(Optional.of(savedRecordFor(request(1), "key-1")));
        assertThrows(ConflictException.class, () -> service.createOrder(request(2), "key-1"));
    }

    @Test
    void customerCannotReadAnotherCustomersOrder() {
        OrderEntity order = new OrderEntity();
        User other = new User();
        other.setId(UUID.randomUUID());
        order.setCustomer(other);
        when(orderRepository.findById(any())).thenReturn(Optional.of(order));
        assertThrows(AccessDeniedException.class, () -> service.getOrder(UUID.randomUUID()));
    }

    private void stubCreation() {
        when(idempotencyRecordRepository.findByCustomer_IdAndIdempotencyKey(customerId, "key-1"))
                .thenReturn(Optional.empty());
        when(restaurantRepository.findById(restaurantId)).thenReturn(Optional.of(restaurant));
        when(menuItemRepository.findAllByIdInAndRestaurant_Id(List.of(menuItemId), restaurantId))
                .thenReturn(List.of(menuItem));
        when(orderRepository.save(any(OrderEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CreateOrderRequest request(int quantity) {
        return new CreateOrderRequest(restaurantId,
                List.of(new CreateOrderItemRequest(menuItemId, quantity)));
    }

    private IdempotencyRecord savedRecordFor(CreateOrderRequest request, String key) {
        // The service-generated hash is intentionally opaque; this record represents
        // an existing request with a different canonical payload in the test fixture.
        IdempotencyRecord record = new IdempotencyRecord();
        record.setCustomer(customer);
        record.setIdempotencyKey(key);
        record.setRequestHash("different-request-hash");
        record.setOrder(new OrderEntity());
        return record;
    }

    private String hash(CreateOrderRequest request) {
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
            throw new IllegalStateException(ex);
        }
    }
}
