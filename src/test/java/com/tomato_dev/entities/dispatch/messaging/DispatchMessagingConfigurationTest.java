package com.tomato_dev.entities.dispatch.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DispatchMessagingConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(DispatchMessagingConfiguration.class, TestConnectionFactoryConfiguration.class);

    @Test
    void disabledMessagingCreatesNoRabbitDispatchBeans() {
        contextRunner
                .withPropertyValues("app.dispatch.messaging.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(RabbitAdmin.class);
                    assertThat(context).doesNotHaveBean("dispatchExchange");
                    assertThat(context).doesNotHaveBean("orderReadyQueue");
                    assertThat(context).doesNotHaveBean("orderReadyBinding");
                    assertThat(context).doesNotHaveBean("dispatchEventsQueue");
                    assertThat(context).doesNotHaveBean("dispatchRabbitTemplate");
                });
    }

    @Test
    void enabledMessagingCreatesRabbitDispatchConfiguration() {
        contextRunner
                .withPropertyValues("app.dispatch.messaging.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(RabbitAdmin.class);
                    assertThat(context).hasBean("dispatchExchange");
                    assertThat(context).hasBean("orderReadyQueue");
                    assertThat(context).hasBean("orderReadyBinding");
                    assertThat(context).hasBean("dispatchEventsQueue");
                    assertThat(context).hasBean("dispatchRabbitTemplate");
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConnectionFactoryConfiguration {

        @Bean
        ConnectionFactory connectionFactory() {
            return mock(ConnectionFactory.class);
        }

        @Bean
        static BeanPostProcessor preventBrokerAccessInConfigurationTest() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessBeforeInitialization(Object bean, String beanName) {
                    if (bean instanceof RabbitAdmin rabbitAdmin) {
                        rabbitAdmin.setAutoStartup(false);
                    }
                    return bean;
                }
            };
        }
    }
}
