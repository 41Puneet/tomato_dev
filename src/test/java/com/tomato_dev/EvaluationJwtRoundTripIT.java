package com.tomato_dev;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.auth.security.JwtService;
import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.Role;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.restaurant.repository.RestaurantRepository;
import com.tomato_dev.entities.rider.service.RiderLocationService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "tomato.eval.enabled=true",
        "app.dispatch.messaging.enabled=false"
})
@AutoConfigureMockMvc
class EvaluationJwtRoundTripIT {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired RestaurantRepository restaurantRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired JwtService jwtService;

    @MockitoBean RiderLocationService riderLocationService;

    @Test
    void generatedTokensAuthenticateAndPreserveRoleOwnershipRules() throws Exception {
        String request = """
                {"riders":2,"restaurants":1,"customers":2,
                 "near":{"lat":28.6139,"lng":77.2090},"rider_capacity":2}
                """;
        JsonNode actors = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        String riderOneToken = actors.get("riders").get(0).get("token").asText();
        UUID riderTwoId = UUID.fromString(actors.get("riders").get(1).get("id").asText());
        mockMvc.perform(get("/api/riders/{id}/offers", riderTwoId)
                        .header("Authorization", "Bearer " + riderOneToken))
                .andExpect(status().isForbidden());

        String customerOneToken = actors.get("customers").get(0).get("token").asText();
        User customerTwo = userRepository.findById(UUID.fromString(
                actors.get("customers").get(1).get("id").asText())).orElseThrow();
        Restaurant restaurant = restaurantRepository.findById(UUID.fromString(
                actors.get("restaurants").get(0).get("id").asText())).orElseThrow();
        OrderEntity order = new OrderEntity();
        order.setCustomer(customerTwo);
        order.setRestaurant(restaurant);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotal(BigDecimal.TEN);
        order.setCapacityRequired(1);
        order = orderRepository.saveAndFlush(order);

        mockMvc.perform(get("/api/orders/{id}", order.getId())
                        .header("Authorization", "Bearer " + customerOneToken))
                .andExpect(status().isForbidden());

        User admin = new User();
        admin.setEmail("audit-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPassword("unused");
        admin.setFullName("Audit Admin");
        admin.setPhoneNumber("9" + String.format("%09d", Math.abs(admin.getEmail().hashCode())));
        admin.setRole(Role.ADMIN);
        admin.setEnabled(true);
        admin = userRepository.saveAndFlush(admin);

        mockMvc.perform(get("/api/orders/{id}", order.getId())
                        .header("Authorization", "Bearer " + jwtService.generateToken(admin)))
                .andExpect(status().isOk());
    }
}
