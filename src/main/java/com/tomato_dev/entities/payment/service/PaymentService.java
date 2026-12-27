package com.tomato_dev.entities.payment.service;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.common.enums.PaymentStatus;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.payment.Payment;
import com.tomato_dev.entities.payment.dto.PaymentResponse;
import com.tomato_dev.entities.payment.repository.PaymentRepository;

@Service
public class PaymentService {
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;

    public PaymentService(UserRepository userRepository, OrderRepository orderRepository,
                          PaymentRepository paymentRepository, PaymentProvider paymentProvider) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
    }

    @Transactional
    public PaymentResponse initiate(UUID orderId) {
        User customer = currentUser();
        OrderEntity order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new BusinessException("You are not authorized to pay for this order");
        }
        if (order.getStatus() != com.tomato_dev.entities.common.enums.OrderStatus.PENDING_PAYMENT) {
            throw new BusinessException("Payment can only be initiated for a pending order");
        }

        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (payment == null) {
            payment = new Payment();
            payment.setOrder(order);
            payment.setAmount(order.getTotal());
            payment.setStatus(PaymentStatus.PENDING);
            payment = paymentRepository.save(payment);
        } else if (payment.getStatus() == PaymentStatus.SUCCESS) {
            return response(payment, true, payment.getProviderTransactionId(), "Payment already succeeded");
        } else if (payment.getStatus() == PaymentStatus.REFUNDED) {
            throw new BusinessException("A refunded payment cannot be initiated again");
        } else {
            payment.setAmount(order.getTotal());
            payment.setStatus(PaymentStatus.PENDING);
            payment = paymentRepository.save(payment);
        }

        PaymentProvider.PaymentProviderResult providerResult = paymentProvider.initiate(payment);
        if (providerResult.providerPaymentId() != null) {
            payment.setProviderTransactionId(providerResult.providerPaymentId());
            paymentRepository.save(payment);
        }
        return response(payment, providerResult.configured(), providerResult.providerPaymentId(), providerResult.message());
    }

    private PaymentResponse response(Payment payment, boolean configured, String providerId, String message) {
        return new PaymentResponse(payment.getId(), payment.getOrder().getId(), payment.getAmount(),
                payment.getStatus(), configured, providerId, message);
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException("Authentication is required");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
    }
}
