package com.tomato_dev.entities.dispatch.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.support.converter.SimpleMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableRabbit
@ConditionalOnProperty(name = "app.dispatch.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class DispatchMessagingConfiguration {
    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    @Bean
    public DirectExchange dispatchExchange(
            @Value("${app.dispatch.exchange:tomato.dispatch}") String name) {
        return new DirectExchange(name, true, false);
    }

    @Bean
    public Queue orderReadyQueue(@Value("${app.dispatch.order-ready-queue:tomato.dispatch.order-ready}") String name) {
        return QueueBuilder.durable(name).build();
    }

    @Bean
    public Binding orderReadyBinding(Queue orderReadyQueue, DirectExchange dispatchExchange,
                                     @Value("${app.dispatch.order-ready-routing-key:order.ready}") String routingKey) {
        return BindingBuilder.bind(orderReadyQueue).to(dispatchExchange).with(routingKey);
    }

    @Bean
    public Queue dispatchEventsQueue(@Value("${app.dispatch.order-ready-queue:tomato.dispatch.order-ready}") String name) {
        return QueueBuilder.durable(name + ".events").build();
    }

    @Bean
    public RabbitTemplate dispatchRabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(new SimpleMessageConverter());
        template.setMandatory(true);
        return template;
    }
}
