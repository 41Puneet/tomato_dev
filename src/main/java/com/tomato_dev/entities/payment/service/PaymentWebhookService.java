package com.tomato_dev.entities.payment.service;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.enums.PaymentStatus;
import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.common.exception.ConflictException;
import com.tomato_dev.entities.common.exception.ResourceNotFoundException;
import com.tomato_dev.entities.dispatch.OutboxEvent;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.order.repository.OrderRepository;
import com.tomato_dev.entities.order.service.OrderStateMachine;
import com.tomato_dev.entities.payment.Payment;
import com.tomato_dev.entities.payment.WebhookEvent;
import com.tomato_dev.entities.payment.dto.PaymentWebhookRequest;
import com.tomato_dev.entities.payment.dto.PaymentWebhookResponse;
import com.tomato_dev.entities.payment.repository.PaymentRepository;
import com.tomato_dev.entities.payment.repository.WebhookRepository;

@Service
public class PaymentWebhookService {
    private final ObjectMapper objectMapper;
    private final PaymentSignatureService signatureService;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final WebhookRepository webhookRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final OrderStateMachine orderStateMachine;

    public PaymentWebhookService(ObjectMapper objectMapper, PaymentSignatureService signatureService,
                                 OrderRepository orderRepository, PaymentRepository paymentRepository,
                                 WebhookRepository webhookRepository, OutboxEventRepository outboxEventRepository,
                                 OrderStateMachine orderStateMachine) {
        this.objectMapper = objectMapper;
        this.signatureService = signatureService;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.webhookRepository = webhookRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.orderStateMachine = orderStateMachine;
    }

    @Transactional
    public PaymentWebhookResponse process(String signature, String rawBody) {
        signatureService.verify(signature, rawBody);
        PaymentWebhookRequest request = parse(rawBody);
        validateRequest(request);

        UUID orderId = request.data().order_id();
        OrderEntity order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        WebhookEvent existing = webhookRepository.findByProviderEventIdForUpdate(request.id()).orElse(null);
        if (existing != null && existing.isProcessed()) {
            Payment payment = paymentRepository.findByOrder_Id(orderId).orElse(null);
            return new PaymentWebhookResponse(request.id(), orderId,
                    payment == null ? PaymentStatus.SUCCESS : payment.getStatus(), order.getStatus(), true);
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ConflictException("Cannot pay for a cancelled order");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ConflictException("Order is not awaiting payment");
        }
        if (request.data().amount().compareTo(order.getTotal()) != 0) {
            throw new ConflictException("Webhook amount does not match the order total");
        }

        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order"));
        if (payment.getAmount().compareTo(order.getTotal()) != 0
                || request.data().amount().compareTo(payment.getAmount()) != 0) {
            throw new ConflictException("Webhook amount does not match the payment amount");
        }
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            throw new ConflictException("Payment has already succeeded with a different event");
        }
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new ConflictException("Payment is not in a payable state");
        }

        if (existing == null) {
            existing = new WebhookEvent();
            existing.setProviderEventId(request.id());
        }
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setProviderTransactionId(request.id());
        orderStateMachine.validateTransition(order.getStatus(), OrderStatus.PLACED);
        order.setStatus(OrderStatus.PLACED);
        existing.setProcessed(true);
        webhookRepository.save(existing);
        paymentRepository.save(payment);
        orderRepository.save(order);

        OutboxEvent outbox = new OutboxEvent();
        outbox.setAggregateType("ORDER");
        outbox.setAggregateId(orderId.toString());
        outbox.setEventType("OrderPaid");
        outbox.setPayLoad(rawBody);
        outboxEventRepository.save(outbox);

        return new PaymentWebhookResponse(request.id(), orderId, payment.getStatus(), order.getStatus(), false);
    }

    private PaymentWebhookRequest parse(String rawBody) {
        try {
            return objectMapper.readValue(rawBody, PaymentWebhookRequest.class);
        } catch (Exception ex) {
            throw new BusinessException("Invalid webhook JSON");
        }
    }

    private void validateRequest(PaymentWebhookRequest request) {
        if (request == null || request.id() == null || request.id().isBlank()
                || !"payment.succeeded".equals(request.type()) || request.data() == null
                || request.data().order_id() == null || request.data().amount() == null
                || request.data().amount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Invalid payment webhook payload");
        }
    }
}
