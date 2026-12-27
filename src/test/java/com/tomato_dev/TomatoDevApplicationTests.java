package com.tomato_dev;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
		"app.dispatch.messaging.enabled=false",
		"spring.rabbitmq.host=127.0.0.1",
		"spring.rabbitmq.port=1"
})
class TomatoDevApplicationTests {

	@Autowired
	ApplicationContext applicationContext;

	@Test
	void contextLoadsWithoutRabbitWhenDispatchMessagingIsDisabled() {
		assertThat(applicationContext.getBeansOfType(org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry.class))
				.isEmpty();
		assertThat(applicationContext.getBeansOfType(org.springframework.amqp.rabbit.connection.ConnectionFactory.class))
				.isEmpty();
		assertThat(applicationContext.containsBean("rabbitAdmin")).isFalse();
		assertThat(applicationContext.containsBean("dispatchRabbitTemplate")).isFalse();
		assertThat(applicationContext.containsBean("outboxPublisher")).isFalse();
		assertThat(applicationContext.containsBean("dispatchConsumer")).isFalse();
		assertThat(applicationContext.containsBean("offerExpirationScheduler")).isFalse();
	}

}
