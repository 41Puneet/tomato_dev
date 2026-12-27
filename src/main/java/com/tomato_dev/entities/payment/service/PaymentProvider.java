package com.tomato_dev.entities.payment.service;

import com.tomato_dev.entities.payment.Payment;

public interface PaymentProvider {
    PaymentProviderResult initiate(Payment payment);

    record PaymentProviderResult(boolean configured, String providerPaymentId, String message) {}
}
