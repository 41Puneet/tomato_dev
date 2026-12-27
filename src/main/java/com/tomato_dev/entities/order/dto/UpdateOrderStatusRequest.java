package com.tomato_dev.entities.order.dto;

import com.tomato_dev.entities.common.enums.OrderStatus;

import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(
        @NotNull(message = "Status is required")
        OrderStatus status
) {}
