package com.tomato_dev.entities.payment.dto;

import java.util.UUID;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.PaymentStatus;

public record PaymentWebhookResponse(
        String eventId,
        UUID orderId,
        PaymentStatus paymentStatus,
        OrderStatus orderStatus,
        boolean duplicate
) {}
