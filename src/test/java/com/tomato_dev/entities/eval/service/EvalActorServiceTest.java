package com.tomato_dev.entities.eval.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.auth.security.JwtService;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.eval.dto.EvalActorsRequest;
import com.tomato_dev.entities.eval.dto.EvalActorsResponse;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.Rider;
import com.tomato_dev.entities.rider.repository.RiderRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class EvalActorServiceTest {
    @Mock UserRepository userRepository;
    @Mock RiderRepository riderRepository;
    @Mock RestaurantRepository restaurantRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @Mock RiderLocationService locationService;

    @Test
    void endpointIsDisabledByDefault() {
        EvalActorService service = service(false, 500);
        assertThrows(ResponseStatusException.class, () -> service.create(request(1, 1, 1)));
    }

    @Test
    void createsActorsWithRolesCapacityTokensAndInitializedLocation() {
        when(passwordEncoder.encode(any())).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });
        when(userRepository.findByEmail(any())).thenReturn(Optional.empty());
        when(jwtService.generateToken(any(User.class))).thenReturn("jwt");
        when(riderRepository.findByUser_Id(any())).thenReturn(Optional.empty());
        when(riderRepository.save(any(Rider.class))).thenAnswer(invocation -> {
            Rider rider = invocation.getArgument(0);
            if (rider.getId() == null) rider.setId(UUID.randomUUID());
            return rider;
        });
        when(restaurantRepository.findByUser_Id(any())).thenReturn(Optional.empty());
        when(restaurantRepository.save(any())).thenAnswer(invocation -> {
            com.tomato_dev.entities.restaurant.Restaurant restaurant = invocation.getArgument(0);
            restaurant.setId(UUID.randomUUID());
            return restaurant;
        });

        EvalActorsResponse response = service(true, 10).create(request(1, 1, 1));

        assertEquals(1, response.riders().size());
        assertEquals(1, response.restaurants().size());
        assertEquals(1, response.customers().size());
        assertEquals(2, response.riders().getFirst().capacity());
        assertEquals("jwt", response.riders().getFirst().token());
        org.mockito.Mockito.verify(locationService).initializeLocation(any(), any(), any());
    }

    @Test
    void rejectsCountsAboveConfiguredMaximum() {
        assertThrows(RuntimeException.class, () -> service(true, 1).create(request(1, 1, 0)));
    }

    private EvalActorService service(boolean enabled, int max) {
        return new EvalActorService(userRepository, riderRepository, restaurantRepository,
                passwordEncoder, jwtService, locationService, enabled, max);
    }

    private EvalActorsRequest request(int riders, int restaurants, int customers) {
        return new EvalActorsRequest(riders, restaurants, customers,
                new EvalActorsRequest.Near(new BigDecimal("28.6139"), new BigDecimal("77.2090")), 2);
    }
}
