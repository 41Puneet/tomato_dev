package com.tomato_dev.entities.payment.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.tomato_dev.entities.common.enums.PaymentStatus;

public record PaymentResponse(
        UUID paymentId,
        UUID orderId,
        BigDecimal amount,
        PaymentStatus status,
        boolean providerConfigured,
        String providerPaymentId,
        String message
) {}
