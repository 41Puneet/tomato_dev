package com.tomato_dev;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;

@SpringBootApplication
@EnableScheduling
@EnableRabbit
public class TomatoDevApplication {

	public static void main(String[] args) {
		SpringApplication.run(TomatoDevApplication.class, args);
	}

}
