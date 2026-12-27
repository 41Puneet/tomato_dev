package com.tomato_dev.entities.payment.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentWebhookRequest(
        String id,
        String type,
        PaymentWebhookData data
) {
    public record PaymentWebhookData(UUID order_id, BigDecimal amount) {}
}
