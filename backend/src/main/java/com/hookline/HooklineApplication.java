package com.hookline;

import com.hookline.config.HooklineDeliveryProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(HooklineDeliveryProperties.class)
public class HooklineApplication {

    public static void main(String[] args) {
        SpringApplication.run(HooklineApplication.class, args);
    }
}
