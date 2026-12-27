package com.tomato_dev.entities.payment.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato_dev.entities.common.dto.ApiResponse;
import com.tomato_dev.entities.payment.dto.PaymentResponse;
import com.tomato_dev.entities.payment.dto.PaymentWebhookResponse;
import com.tomato_dev.entities.payment.service.PaymentService;
import com.tomato_dev.entities.payment.service.PaymentWebhookService;

@RestController
@RequestMapping("/api")
public class PaymentController {
    private final PaymentService paymentService;
    private final PaymentWebhookService webhookService;

    public PaymentController(PaymentService paymentService, PaymentWebhookService webhookService) {
        this.paymentService = paymentService;
        this.webhookService = webhookService;
    }

    @PostMapping("/orders/{orderId}/payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> initiate(@PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success("Payment initiation created", paymentService.initiate(orderId)));
    }

    @PostMapping("/payments/webhook")
    public ResponseEntity<ApiResponse<PaymentWebhookResponse>> webhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody String rawBody) {
        return ResponseEntity.ok(ApiResponse.success("Webhook processed", webhookService.process(signature, rawBody)));
    }
}
