package com.tomato_dev.entities.eval.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.eval.dto.EvalActorsRequest;
import com.tomato_dev.entities.eval.dto.EvalActorsResponse;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import com.tomato_dev.entities.auth.security.JwtService;

@Service
public class EvalActorService {
    private final UserRepository userRepository;
    private final RiderRepository riderRepository;
    private final RestaurantRepository restaurantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RiderLocationService riderLocationService;
    private final boolean enabled;
    private final int maxActors;

    public EvalActorService(UserRepository userRepository, RiderRepository riderRepository,
                            RestaurantRepository restaurantRepository, PasswordEncoder passwordEncoder,
                            JwtService jwtService, RiderLocationService riderLocationService,
                            @Value("${tomato.eval.enabled:false}") boolean enabled,
                            @Value("${tomato.eval.max-actors:500}") int maxActors) {
        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.riderLocationService = riderLocationService;
        this.enabled = enabled;
        this.maxActors = maxActors;
    }

    @Transactional
    public EvalActorsResponse create(EvalActorsRequest request) {
        if (!enabled) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Not found");
        validate(request);
        String batch = fingerprint(request);
        List<EvalActorsResponse.RiderActor> riders = new ArrayList<>();
        for (int i = 0; i < request.riders(); i++) {
            User user = getOrCreateUser("rider", batch, i, Role.RIDER);
            Rider rider = riderRepository.findByUser_Id(user.getId()).orElseGet(() -> {
                Rider value = new Rider();
                value.setUser(user);
                value.setCapacity(request.rider_capacity());
                value.setReservedCapacity(0);
                value.setOnline(true);
                return riderRepository.save(value);
            });
            rider.setCapacity(request.rider_capacity());
            rider.setOnline(true);
            rider = riderRepository.save(rider);
            riderLocationService.initializeLocation(rider.getId(),
                    boundedLatitude(request.near().lat().add(offset(i, true))),
                    boundedLongitude(request.near().lng().add(offset(i, false))));
            riders.add(new EvalActorsResponse.RiderActor(rider.getId(), jwtService.generateToken(user), rider.getCapacity()));
        }
        List<EvalActorsResponse.RestaurantActor> restaurants = new ArrayList<>();
        for (int i = 0; i < request.restaurants(); i++) {
            User user = getOrCreateUser("restaurant", batch, i, Role.RESTAURANT);
            int index = i;
            Restaurant restaurant = restaurantRepository.findByUser_Id(user.getId()).orElseGet(() -> {
                Restaurant value = new Restaurant();
                value.setUser(user);
                value.setRestaurantName("Evaluation Restaurant " + index);
                value.setAddress("Evaluation location");
                value.setLatitude(request.near().lat().doubleValue());
                value.setLongitude(request.near().lng().doubleValue());
                return restaurantRepository.save(value);
            });
            restaurants.add(new EvalActorsResponse.RestaurantActor(restaurant.getId(), jwtService.generateToken(user)));
        }
        List<EvalActorsResponse.CustomerActor> customers = new ArrayList<>();
        for (int i = 0; i < request.customers(); i++) {
            User user = getOrCreateUser("customer", batch, i, Role.CUSTOMER);
            customers.add(new EvalActorsResponse.CustomerActor(user.getId(), jwtService.generateToken(user)));
        }
        return new EvalActorsResponse(riders, restaurants, customers);
    }

    private User getOrCreateUser(String type, String batch, int index, Role role) {
        String email = "eval-" + batch + "-" + type + "-" + index + "@tomato.local";
        return userRepository.findByEmail(email).orElseGet(() -> {
            User user = new User();
            user.setEmail(email);
            user.setPassword(passwordEncoder.encode("evaluation-only-secret"));
            user.setFullName("Evaluation " + type + " " + index);
            user.setPhoneNumber(phone(type, batch, index));
            user.setRole(role);
            user.setEnabled(true);
            return userRepository.save(user);
        });
    }

    private String phone(String type, String batch, int index) {
        int value = Math.abs((type + batch + index).hashCode()) % 1_000_000_000;
        return String.format("%010d", value);
    }

    private BigDecimal offset(int index, boolean latitude) {
        int row = index / 10;
        int column = index % 10;
        return BigDecimal.valueOf(((latitude ? row : column) - 4.5) * 0.0001);
    }

    private BigDecimal boundedLatitude(BigDecimal value) {
        return value.max(BigDecimal.valueOf(-90)).min(BigDecimal.valueOf(90));
    }

    private BigDecimal boundedLongitude(BigDecimal value) {
        return value.max(BigDecimal.valueOf(-180)).min(BigDecimal.valueOf(180));
    }

    private void validate(EvalActorsRequest request) {
        long total = (long) request.riders() + request.restaurants() + request.customers();
        if (total > maxActors || request.riders() > maxActors || request.restaurants() > maxActors
                || request.customers() > maxActors) {
            throw new BusinessException("Requested evaluation actor count exceeds the configured maximum");
        }
        if (request.near().lat().doubleValue() < -90 || request.near().lat().doubleValue() > 90
                || request.near().lng().doubleValue() < -180 || request.near().lng().doubleValue() > 180) {
            throw new BusinessException("Evaluation coordinates are outside their valid range");
        }
    }

    private String fingerprint(EvalActorsRequest request) {
        String value = request.riders() + ":" + request.restaurants() + ":" + request.customers()
                + ":" + request.near().lat().toPlainString() + ":" + request.near().lng().toPlainString()
                + ":" + request.rider_capacity();
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not create evaluation batch fingerprint", ex);
        }
    }
}
