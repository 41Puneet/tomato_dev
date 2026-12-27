package com.tomato_dev.entities.dispatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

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
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.dto.NearbyRiderResponse;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;

@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.flyway.ignore-migration-patterns=versioned:missing",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.dispatch.messaging.enabled=false",
        "app.security.jwt-secret=VG9tYXRvRGV2ZWxvcG1lbnRLZXlGb3JUb21hdG9Qcm9qZWN0MjAyNA==",
        "app.security.jwt-expiration=3600000"
})
@Import({DispatchService.class, DispatchPostgresConcurrencyIT.RedisBoundaryConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EnabledIfEnvironmentVariable(named = "TEST_POSTGRES_URL", matches = ".+")
class DispatchPostgresConcurrencyIT {
    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TEST_POSTGRES_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_POSTGRES_USERNAME", "tomato"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_POSTGRES_PASSWORD", "tomato"));
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @Autowired UserRepository userRepository;
    @Autowired RiderRepository riderRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired DispatchOfferRepository offerRepository;
    @Autowired RestaurantRepository restaurantRepository;
    @Autowired OutboxEventRepository outboxRepository;
    @Autowired DispatchService dispatchService;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired RiderLocationService locationService;

    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void beforeEach() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        when(locationService.isOnline(any(UUID.class))).thenReturn(true);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void concurrentAcceptancesAssignAnOrderExactlyOnce() throws Exception {
        User customer = user("customer-double", Role.CUSTOMER);
        Restaurant restaurant = restaurant(user("restaurant-double", Role.RESTAURANT));
        Rider first = rider(user("rider-double-1", Role.RIDER), 10, 0);
        Rider second = rider(user("rider-double-2", Role.RIDER), 10, 0);
        OrderEntity order = order(customer, restaurant, 2);
        DispatchOffer firstOffer = offer(order, first, Instant.now().plusSeconds(60));
        DispatchOffer secondOffer = offer(order, second, Instant.now().plusSeconds(60));

        List<Throwable> results = runConcurrently(
                () -> accept(first, firstOffer), () -> accept(second, secondOffer));

        OrderEntity savedOrder = orderRepository.findById(order.getId()).orElseThrow();
        List<DispatchOffer> savedOffers = offerRepository.findByOrder_Id(order.getId());
        assertEquals(1, results.stream().filter(result -> result == null).count());
        assertEquals(1, savedOffers.stream().filter(o -> o.getStatus() == OfferStatus.ACCEPTED).count());
        assertNotNull(savedOrder.getRider());
        assertEquals(savedOrder.getRider().getId(), savedOffers.stream()
                .filter(o -> o.getStatus() == OfferStatus.ACCEPTED).findFirst().orElseThrow().getRider().getId());
        assertEquals(1, results.stream().filter(result -> result != null).count());
    }

    @Test
    void concurrentAcceptancesCannotOverflowRiderCapacity() throws Exception {
        User customer = user("customer-capacity", Role.CUSTOMER);
        Restaurant restaurant = restaurant(user("restaurant-capacity", Role.RESTAURANT));
        Rider rider = rider(user("rider-capacity", Role.RIDER), 2, 0);
        OrderEntity firstOrder = order(customer, restaurant, 2);
        OrderEntity secondOrder = order(customer, restaurant, 2);
        DispatchOffer firstOffer = offer(firstOrder, rider, Instant.now().plusSeconds(60));
        DispatchOffer secondOffer = offer(secondOrder, rider, Instant.now().plusSeconds(60));

        List<Throwable> results = runConcurrently(
                () -> accept(rider, firstOffer), () -> accept(rider, secondOffer));

        Rider savedRider = riderRepository.findById(rider.getId()).orElseThrow();
        assertEquals(1, results.stream().filter(result -> result == null).count());
        assertEquals(2, savedRider.getReservedCapacity());
        assertEquals(1, List.of(firstOrder, secondOrder).stream()
                .map(order -> orderRepository.findById(order.getId()).orElseThrow())
                .filter(order -> order.getRider() != null).count());
    }

    @Test
    void expiredOfferIsRejectedBeforeSchedulerRuns() {
        User customer = user("customer-late", Role.CUSTOMER);
        Restaurant restaurant = restaurant(user("restaurant-late", Role.RESTAURANT));
        Rider rider = rider(user("rider-late", Role.RIDER), 2, 0);
        OrderEntity order = order(customer, restaurant, 2);
        DispatchOffer offer = offer(order, rider, Instant.now().minusSeconds(1));

        setAuthentication(rider.getUser());
        Throwable rejection = transactionTemplate.execute(status -> {
            try {
                dispatchService.acceptOffer(rider.getId(), offer.getId());
                return null;
            } catch (Throwable ex) {
                return ex;
            }
        });
        assertNotNull(rejection);
        assertEquals(ConflictException.class, rejection.getClass());

        assertEquals(OfferStatus.EXPIRED, offerRepository.findById(offer.getId()).orElseThrow().getStatus());
        assertEquals(0, riderRepository.findById(rider.getId()).orElseThrow().getReservedCapacity());
        assertEquals(null, orderRepository.findById(order.getId()).orElseThrow().getRider());
    }

    @Test
    void duplicateOrderReadyProcessingDoesNotCreateDuplicateOffer() {
        User customer = user("customer-idempotent", Role.CUSTOMER);
        Restaurant restaurant = restaurant(user("restaurant-idempotent", Role.RESTAURANT));
        Rider rider = rider(user("rider-idempotent", Role.RIDER), 5, 0);
        OrderEntity order = order(customer, restaurant, 1);
        when(locationService.findNearbyRiders(restaurant.getLatitude(), restaurant.getLongitude(), 5))
                .thenReturn(List.of(new NearbyRiderResponse(rider.getId(), BigDecimal.ZERO, BigDecimal.ZERO, 1,
                        Instant.now())));

        transactionTemplate.executeWithoutResult(ignored -> dispatchService.dispatchOrder(order.getId()));
        transactionTemplate.executeWithoutResult(ignored -> dispatchService.dispatchOrder(order.getId()));

        assertEquals(1, offerRepository.findByOrder_Id(order.getId()).size());
    }

    private void accept(Rider rider, DispatchOffer offer) {
        setAuthentication(rider.getUser());
        transactionTemplate.executeWithoutResult(ignored ->
                dispatchService.acceptOffer(rider.getId(), offer.getId()));
        SecurityContextHolder.clearContext();
    }

    private List<Throwable> runConcurrently(Runnable first, Runnable second)
            throws InterruptedException, ExecutionException {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Future<Throwable> firstResult = executor.submit(() -> runTask(first, ready, start));
        Future<Throwable> secondResult = executor.submit(() -> runTask(second, ready, start));
        if (!ready.await(10, TimeUnit.SECONDS)) throw new AssertionError("Concurrent tasks did not become ready");
        start.countDown();
        List<Throwable> results = java.util.Arrays.asList(firstResult.get(), secondResult.get());
        executor.shutdownNow();
        return results;
    }

    private Throwable runTask(Runnable task, CountDownLatch ready, CountDownLatch start) {
        try {
            ready.countDown();
            start.await(10, TimeUnit.SECONDS);
            task.run();
            return null;
        } catch (Throwable ex) {
            return ex;
        }
    }

    private User user(String suffix, Role role) {
        User user = new User();
        user.setEmail(suffix + "@example.com");
        user.setPassword("password");
        user.setFullName(suffix);
        user.setPhoneNumber(String.format("%010d", Math.abs(suffix.hashCode()) % 1_000_000_000));
        user.setRole(role);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private Restaurant restaurant(User user) {
        Restaurant restaurant = new Restaurant();
        restaurant.setUser(user);
        restaurant.setRestaurantName("Test Restaurant");
        restaurant.setAddress("Test Address");
        restaurant.setLatitude(28.6139);
        restaurant.setLongitude(77.2090);
        restaurant.setActive(true);
        return transactionTemplate.execute(status -> {
            return entitySaveRestaurant(restaurant);
        });
    }

    private Restaurant entitySaveRestaurant(Restaurant restaurant) {
        return restaurantRepository.saveAndFlush(restaurant);
    }

    private Rider rider(User user, int capacity, int reservedCapacity) {
        Rider rider = new Rider();
        rider.setUser(user);
        rider.setCapacity(capacity);
        rider.setReservedCapacity(reservedCapacity);
        rider.setOnline(true);
        return riderRepository.saveAndFlush(rider);
    }

    private OrderEntity order(User customer, Restaurant restaurant, int capacityRequired) {
        OrderEntity order = new OrderEntity();
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.READY);
        order.setTotal(BigDecimal.TEN);
        order.setCapacityRequired(capacityRequired);
        return orderRepository.saveAndFlush(order);
    }

    private DispatchOffer offer(OrderEntity order, Rider rider, Instant expiresAt) {
        DispatchOffer offer = new DispatchOffer();
        offer.setOrder(order);
        offer.setRider(rider);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(expiresAt);
        return offerRepository.saveAndFlush(offer);
    }

    private void setAuthentication(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), "password",
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))));
    }

    @TestConfiguration
    static class RedisBoundaryConfig {
        @Bean
        @Primary
        RiderLocationService riderLocationService() {
            return org.mockito.Mockito.mock(RiderLocationService.class);
        }
    }
}
