package com.tomato_dev.entities.dispatch.messaging;

import java.util.UUID;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.tomato_dev.entities.common.exception.BusinessException;
import com.tomato_dev.entities.dispatch.service.DispatchService;

@Component
@ConditionalOnProperty(name = "app.dispatch.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class DispatchConsumer {
    private final ObjectMapper objectMapper;
    private final DispatchService dispatchService;

    public DispatchConsumer(ObjectMapper objectMapper, DispatchService dispatchService) {
        this.objectMapper = objectMapper;
        this.dispatchService = dispatchService;
    }

    @RabbitListener(queues = "${app.dispatch.order-ready-queue:tomato.dispatch.order-ready}")
    public void consume(String payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            if (root != null && root.isTextual()) {
                root = objectMapper.readTree(root.textValue());
            }
            if (root == null || root.get("orderId") == null) {
                throw new BusinessException("OrderReady event does not contain orderId");
            }
            UUID orderId = UUID.fromString(root.get("orderId").asText());
            dispatchService.dispatchOrder(orderId);
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger(DispatchConsumer.class)
                    .error("Could not process OrderReady dispatch event payload={}", payload, ex);
            throw new BusinessException("Could not process OrderReady dispatch event");
        }
    }
}
