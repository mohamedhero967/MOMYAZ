package com.momyaz;

import com.momyaz.common.config.MomyazProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
@EnableConfigurationProperties(MomyazProperties.class)
public class MomyazApplication {

    public static void main(String[] args) {
        SpringApplication.run(MomyazApplication.class, args);
    }
}
