package com.peng.tingshu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

// 这是一个组合注解，整合了 @Configuration、@EnableAutoConfiguration 和 @ComponentScan 注解的功能。
// 表明该类是 Spring Boot 应用的主配置类，exclude 参数用于排除 DataSourceAutoConfiguration 类，
// 即阻止 Spring Boot 自动进行数据源配置，适用于不需要数据库连接的场景。
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
// 启用 Spring Cloud OpenFeign 客户端功能，Spring Boot 会自动扫描带有 @FeignClient 注解的接口，
// 并创建对应的代理实现类，用于声明式地调用远程服务。
@EnableFeignClients
// 启用 Spring 的异步方法执行功能，被 @Async 注解标记的方法会在线程池中异步执行，
// 有助于提高应用的响应性能。
@EnableAsync
// 启用 Spring 的定时任务功能，允许使用 @Scheduled 注解标记方法，
// 让 Spring 按照指定的时间规则定时执行这些方法。
@EnableScheduling
public class ServiceSearchApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceSearchApplication.class, args);
    }

}
