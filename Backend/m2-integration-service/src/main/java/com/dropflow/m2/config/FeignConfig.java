package com.dropflow.m2.config;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/** Dans sa propre classe (et non sur la classe main) pour que les tests @WebMvcTest ne chargent pas les clients Feign. */
@Configuration
@EnableFeignClients(basePackages = "com.dropflow.m2.client")
public class FeignConfig {
}
