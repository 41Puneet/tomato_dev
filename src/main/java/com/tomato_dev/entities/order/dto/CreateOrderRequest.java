
package com.tomato_dev.entities.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record CreateOrderRequest(

        @NotNull(message = "Restaurant ID is required")
        UUID restaurantId,

        @NotEmpty(message = "Order must contain at least one item")
        List<@NotNull @Valid CreateOrderItemRequest> items

) {}
