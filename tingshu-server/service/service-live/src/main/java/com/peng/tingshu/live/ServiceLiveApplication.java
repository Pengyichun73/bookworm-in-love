package com.peng.tingshu.live;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@EnableFeignClients(basePackages = "com.peng.tingshu.user.client")
@org.springframework.context.annotation.Import({
        com.peng.tingshu.common.login.aspect.LoginAspect.class,
        com.peng.tingshu.common.login.service.LoginTokenVerifier.class,
        com.peng.tingshu.common.interceptor.FeignInterceptor.class,
        com.peng.tingshu.common.handler.GlobalExceptionHandler.class})
@EnableAspectJAutoProxy(exposeProxy = true)
public class ServiceLiveApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceLiveApplication.class, args);
    }
}
