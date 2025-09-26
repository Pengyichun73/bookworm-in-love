package com.peng.tingshu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringBootApplication
@EnableFeignClients
public class ServiceAccountApplication {
    public static void main(String[] args) {
        SpringApplication.run(ServiceAccountApplication.class, args);
    }
}
