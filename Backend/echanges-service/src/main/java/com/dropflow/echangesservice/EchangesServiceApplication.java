package com.dropflow.echangesservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class EchangesServiceApplication {
	public static void main(String[] args) {
		SpringApplication.run(EchangesServiceApplication.class, args);
	}
}
