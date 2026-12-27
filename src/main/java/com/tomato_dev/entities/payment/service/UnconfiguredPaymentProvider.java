package com.tomato_dev.entities.payment.service;

import org.springframework.stereotype.Component;

import com.tomato_dev.entities.payment.Payment;

@Component
/**
 * Safe default until a real provider adapter is configured. It creates no
 * provider charge and deliberately leaves the database payment PENDING.
 */
public class UnconfiguredPaymentProvider implements PaymentProvider {
    @Override
    public PaymentProviderResult initiate(Payment payment) {
        return new PaymentProviderResult(
                false,
                null,
                "Payment provider is not configured; payment remains pending"
        );
    }
}
