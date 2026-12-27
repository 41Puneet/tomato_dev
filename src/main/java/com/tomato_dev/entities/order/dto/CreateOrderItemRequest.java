
package com.tomato_dev.entities.order.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateOrderItemRequest(

    @NotNull(message = "Menu item ID is required")
    UUID menuItemId,

    @Positive(message = "Quantity must be greater than zero")
    int quantity

) {}
