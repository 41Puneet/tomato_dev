package com.tomato_dev.entities.dispatch.messaging;

import java.util.List;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.tomato_dev.entities.common.enums.OutboxStatus;
import com.tomato_dev.entities.dispatch.OutboxEvent;
import com.tomato_dev.entities.dispatch.repository.OutboxEventRepository;

@Component
@ConditionalOnProperty(name = "app.dispatch.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final OutboxEventRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final String routingKey;
    private final String queue;

    public OutboxPublisher(OutboxEventRepository repository, RabbitTemplate rabbitTemplate,
                           @Value("${app.dispatch.exchange:tomato.dispatch}") String exchange,
                           @Value("${app.dispatch.order-ready-routing-key:order.ready}") String routingKey,
                           @Value("${app.dispatch.order-ready-queue:tomato.dispatch.order-ready}") String queue) {
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.routingKey = routingKey;
        this.queue = queue;
    }

    @Scheduled(fixedDelayString = "${app.dispatch.outbox-poll-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = repository.findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
        for (OutboxEvent event : events) {
            try {
                String targetRoutingKey = "OrderReady".equals(event.getEventType())
                        ? routingKey : routingKey + ".events";
                rabbitTemplate.invoke(operations -> {
                    operations.convertAndSend(exchange, targetRoutingKey, event.getPayLoad());
                    operations.waitForConfirmsOrDie(5000);
                    return null;
                });
                event.setStatus(OutboxStatus.PUBLISHED);
                repository.save(event);
            } catch (RuntimeException ex) {
                event.setAttempts(event.getAttempts() + 1);
                // Keep it PENDING so the next polling cycle retries publication.
                repository.save(event);
                log.error("Could not publish outbox event {}", event.getId(), ex);
            }
        }
    }
}
