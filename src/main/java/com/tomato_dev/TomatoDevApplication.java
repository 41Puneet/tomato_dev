package com.tomato_dev;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(excludeName = "org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration")
@EnableScheduling
public class TomatoDevApplication {

	public static void main(String[] args) {
		SpringApplication.run(TomatoDevApplication.class, args);
	}

}
