package com.peng.tingshu.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableFeignClients(basePackages = {"com.peng.tingshu.user.client", "com.peng.tingshu.order.client", "com.peng.tingshu.album.client", "com.peng.tingshu.search.client"})
@org.springframework.context.annotation.Import({
        com.peng.tingshu.common.login.aspect.LoginAspect.class,
        com.peng.tingshu.common.login.service.LoginTokenVerifier.class,
        com.peng.tingshu.common.interceptor.FeignInterceptor.class,
        com.peng.tingshu.common.handler.GlobalExceptionHandler.class})
@EnableScheduling
@EnableAspectJAutoProxy(exposeProxy = true)
public class ServiceAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceAiApplication.class, args);
    }
}
